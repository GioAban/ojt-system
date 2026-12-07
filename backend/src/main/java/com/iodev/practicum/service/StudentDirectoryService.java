package com.iodev.practicum.service;

import com.iodev.practicum.dto.StudentDirectoryDtos.DirectoryCompany;
import com.iodev.practicum.dto.StudentDirectoryDtos.DirectoryDepartment;
import com.iodev.practicum.dto.StudentDirectoryDtos.DirectoryList;
import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.CompanyRepository;
import com.iodev.practicum.repository.DepartmentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Batch 19: binubuo ang Companies directory ng student, field por field (walang kopya ng entity). Saklaw: ang
 * mga company ng sariling coordinator at semester ng student (findForAssignment: hindi archived, ang hiling
 * mula sa company link ay kapag approved lang). Department: approved at hindi archived. Ang "N/A" (company
 * lang) ay hindi ipinapakita ang pangalan; ang slots nito ang slots ng company.
 *
 * Q-A5: ang kabuuang slots/filled ng company ay ang suma ng mga department na nakikita ng student, kaya kapag
 * may pending o archived na department, o naiwang "N/A" katabi ng totoong department, puwedeng mas mababa ito
 * kaysa sa bilang ng coordinator.
 *
 * Amendment 2: ang tugma ng skills (SkillMatch) ay kinukuwenta sa bawat request para sa student na tumitingin
 * lang; ang resulta lang ang ipinapadala (hindi ang skills ng student, at walang skills ng ibang student). Ang skills
 * ay nasa company (walang sariling skills ang department), kaya ang bawat department ay may parehong tugma ng
 * company at walang "Best match" hangga't walang department na mas tugma kaysa sa iba.
 */
@Service
public class StudentDirectoryService {

    private final CompanyRepository companies;
    private final DepartmentRepository departments;
    private final CompanySlots slots;
    private final SkillService skills;

    public StudentDirectoryService(CompanyRepository companies, DepartmentRepository departments,
                                   CompanySlots slots, SkillService skills) {
        this.companies = companies;
        this.departments = departments;
        this.slots = slots;
        this.skills = skills;
    }

    @Transactional(readOnly = true)
    public DirectoryList list(Student student) {
        String semester = student.getSemester() == null ? null : student.getSemester().getSemester();
        List<String> mine = skills.studentSkills(student.getId());
        List<DirectoryCompany> list = build(scope(student), mine);
        // May skills: Best match muna, saka bakanteng slots, saka pangalan. Wala: ang dating ayos (pangalan).
        if (!mine.isEmpty()) list = list.stream().sorted(BEST_MATCH).toList();
        return new DirectoryList(semester, Instant.now().toString(), !mine.isEmpty(), list);
    }

    @Transactional(readOnly = true)
    public Optional<DirectoryCompany> one(Student student, Long companyId) {
        if (companyId == null) return Optional.empty();
        List<Company> mine = scope(student).stream().filter(c -> companyId.equals(c.getId())).toList();
        return build(mine, skills.studentSkills(student.getId())).stream().findFirst();
    }

    private List<Company> scope(Student student) {
        Coordinator coordinator = student.getCoordinator();
        if (coordinator == null || student.getSemester() == null) return List.of();
        return companies.findForAssignment(coordinator.getId(), student.getSemester().getId());
    }

    /** Antas ng tugma (mataas muna), saka bakanteng slots, saka pangalan */
    public static final Comparator<DirectoryCompany> BEST_MATCH = Comparator
            .comparingInt((DirectoryCompany c) -> -SkillMatch.rank(c.matchLevel()))
            .thenComparingInt(c -> -c.open())
            .thenComparing(DirectoryCompany::name, String.CASE_INSENSITIVE_ORDER);

    private List<DirectoryCompany> build(List<Company> list, List<String> studentSkills) {
        if (list.isEmpty()) return List.of();
        List<Long> ids = list.stream().map(Company::getId).toList();
        List<Department> visible = departments.findActiveByCompanyIds(ids).stream()
                .filter(StudentDirectoryService::approved)
                .toList();
        Map<Long, Long> filled = slots.filledByDepartment(visible);
        Map<Long, List<Department>> byCompany = visible.stream()
                .collect(Collectors.groupingBy(d -> d.getCompany().getId()));
        Map<Long, List<String>> skillsOf = skills.companySkills(ids);
        LocalDate today = MoaStatus.today();

        List<DirectoryCompany> out = new ArrayList<>();
        for (Company c : list) {
            List<Department> depts = byCompany.getOrDefault(c.getId(), List.of());
            int warningDays = c.getCoordinator() == null ? MoaStatus.DEFAULT_WARNING_DAYS
                    : c.getCoordinator().getMoaWarningDays();

            // Ang "N/A" ay ang slots ng company kapag WALANG totoong department. Kapag may department na, ang
            // naiwang N/A ("No department yet") ay hindi nakikita ng student kaya hindi rin isinasama sa kabuuan.
            List<String> companySkills = skillsOf.getOrDefault(c.getId(), List.of());
            // Iisang tugma para sa company at sa bawat department (ang skills ay nasa company)
            SkillMatch.Result match = SkillMatch.of(companySkills, studentSkills);
            boolean hasReal = depts.stream().anyMatch(d -> !CompanyDepartments.isPlaceholder(d));
            int total = 0;
            int taken = 0;
            boolean partner = false;
            List<Department> shownDepts = new ArrayList<>();
            Map<Long, int[]> counts = new java.util.HashMap<>();
            for (Department d : depts) {
                String moa = MoaStatus.state(MoaStatus.daysLeft(d.getMoaExpiration(), today), warningDays);
                if (MoaStatus.VALID.equals(moa) || MoaStatus.EXPIRING.equals(moa)) partner = true;
                boolean placeholder = CompanyDepartments.isPlaceholder(d);
                if (placeholder && hasReal) continue;
                int s = d.getSlots() == null ? 0 : Math.max(0, d.getSlots());
                int f = filled.getOrDefault(d.getId(), 0L).intValue();
                total += s;
                taken += f;
                // Ang pangalang "N/A" ay hindi kailanman ipinapadala
                if (!placeholder) {
                    shownDepts.add(d);
                    counts.put(d.getId(), new int[]{s, f});
                }
            }
            Map<Long, SkillMatch.Result> deptMatch = new java.util.LinkedHashMap<>();
            if (match != null) for (Department d : shownDepts) deptMatch.put(d.getId(), match);
            Long best = SkillMatch.best(deptMatch);
            List<DirectoryDepartment> shown = new ArrayList<>();
            for (Department d : shownDepts) {
                int s = counts.get(d.getId())[0];
                int f = counts.get(d.getId())[1];
                SkillMatch.Result m = deptMatch.get(d.getId());
                shown.add(new DirectoryDepartment(d.getId(), d.getName(), s, f,
                        CompanySlots.open(s, f), CompanySlots.availability(s, f),
                        m == null ? null : m.matched(), m == null ? null : m.level(),
                        m == null ? null : d.getId().equals(best)));
            }
            shown.sort(Comparator.comparing(DirectoryDepartment::name, String.CASE_INSENSITIVE_ORDER));
            int open = CompanySlots.open(total, taken);

            out.add(new DirectoryCompany(
                    c.getId(), c.getName(), initials(c.getName()), CompanyNatures.label(c),
                    clean(c.getAddress()), clean(c.getLocation()), clean(c.getDescription()),
                    List.copyOf(companySkills), partner,
                    total, taken, open, CompanySlots.availability(total, taken),
                    List.copyOf(shown),
                    match == null ? null : match.matched(), match == null ? null : match.level(),
                    match == null ? null : SkillMatch.recommended(match.level(), open)));
        }
        return out;
    }

    private static boolean approved(Department d) {
        return d.getStatus() == null || "approved".equalsIgnoreCase(d.getStatus().trim());
    }

    private static String clean(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /** Dalawang titik para sa avatar ("Northwind Logistics" → "NL") */
    public static String initials(String name) {
        if (name == null || name.isBlank()) return "?";
        StringBuilder sb = new StringBuilder();
        for (String w : name.trim().split("\\s+")) {
            int cp = w.codePoints().filter(Character::isLetterOrDigit).findFirst().orElse(-1);
            if (cp < 0) continue;
            sb.appendCodePoint(Character.toUpperCase(cp));
            if (sb.codePointCount(0, sb.length()) == 2) break;
        }
        return sb.isEmpty() ? "?" : sb.toString();
    }
}
