package com.iodev.practicum.service;

import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.CompanyRepository;
import com.iodev.practicum.repository.DepartmentRepository;
import com.iodev.practicum.repository.DeploymentQueries;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Company information (Companies → Company information) at ang Excel nito: iisang listahan, iisang pagsasala.
 * Ang mga row ay galing sa DeploymentQueries (kasalukuyang company ng student), kaya pareho ang bilang sa
 * "Deployed students" ng Companies at sa Analytics. Walang hiwalay na table.
 */
@Service
@Transactional(readOnly = true)
public class CompanyInfoListService {

    public static final Set<String> STATUSES = Set.of("deployed_completed", "deployed", "completed", "assigned", "all");
    public static final Set<String> SORTS = Set.of("name", "company", "started", "ended");

    /** Isang row (isang student sa kasalukuyan niyang company) */
    public record Row(Long id, String studentNumber, String firstname, String lastname, String middleInitial,
                      String subjectCode, String year, String status,
                      Long companyId, String companyName, Long departmentId, String departmentName,
                      String address, String contactNumber, String location,
                      String supervisorName, String supervisorPosition, String supervisorEditTarget,
                      String startDate, String endDate, String deployedAt) {}

    public record Filter(String q, Long companyId, Long departmentId, String section, String status,
                         String sort, String dir) {}

    public record Option(Long id, String name) {}

    public record DepartmentOption(Long id, Long companyId, String name) {}

    public record Filters(List<Option> companies, List<DepartmentOption> departments, List<String> sections) {}

    public record Page(List<Row> rows, long total, int page, int size, Filters filters) {}

    @Autowired private DeploymentQueries deploymentQueries;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private DepartmentRepository departmentRepository;

    /** Lahat ng tumutugma (para sa Excel at sa pahina) */
    public List<Row> rows(Long coordinatorId, Long semesterId, Filter f) {
        String status = f.status() == null || !STATUSES.contains(f.status()) ? "deployed_completed" : f.status();
        String q = f.q() == null ? "" : f.q().trim().toLowerCase(Locale.ROOT);
        String section = f.section() == null ? "" : f.section().trim();

        List<Row> out = new ArrayList<>();
        for (Student s : deploymentQueries.placed(coordinatorId, semesterId)) {
            if (!statusMatches(s, status)) continue;
            Department d = s.getDepartment();
            Company c = d.getCompany();
            if (f.companyId() != null && !c.getId().equals(f.companyId())) continue;
            if (f.departmentId() != null && !d.getId().equals(f.departmentId())) continue;
            if (!section.isEmpty() && !section.equalsIgnoreCase(nz(s.getSubjectCode()))) continue;
            Row r = row(s);
            if (!q.isEmpty() && !haystack(r).contains(q)) continue;
            out.add(r);
        }
        out.sort(comparator(f.sort(), f.dir()));
        return out;
    }

    public Page page(Long coordinatorId, Long semesterId, Filter f, int page, int size) {
        int pageSize = size <= 0 ? 10 : Math.min(size, 100);
        List<Row> all = rows(coordinatorId, semesterId, f);
        int last = Math.max(0, (all.size() - 1) / pageSize);
        // Gaya ng registrations (Batch 9): kapag lampas ang page, ang huling page ang ibinabalik
        int p = Math.min(Math.max(0, page), last);
        int from = p * pageSize;
        List<Row> slice = from >= all.size() ? List.of() : all.subList(from, Math.min(all.size(), from + pageSize));
        return new Page(slice, all.size(), p, pageSize, filters(coordinatorId, semesterId));
    }

    /** Mga pagpipilian sa filter: sariling company/department sa semester na ito, at mga section ng mga student */
    public Filters filters(Long coordinatorId, Long semesterId) {
        List<Company> companies = companyRepository.findForAssignment(coordinatorId, semesterId);
        List<Option> companyOptions = companies.stream()
                .sorted(Comparator.comparing(Company::getName, String.CASE_INSENSITIVE_ORDER))
                .map(c -> new Option(c.getId(), c.getName())).toList();
        List<DepartmentOption> departments = companies.isEmpty() ? List.of()
                : departmentRepository.findActiveByCompanyIds(companies.stream().map(Company::getId).toList()).stream()
                        .filter(d -> d.getStatus() == null || "approved".equalsIgnoreCase(d.getStatus().trim()))
                        .map(d -> new DepartmentOption(d.getId(), d.getCompany().getId(),
                                SupervisorResolver.departmentLabel(d.getName())))
                        .sorted(Comparator.comparing(DepartmentOption::name, String.CASE_INSENSITIVE_ORDER))
                        .toList();
        Set<String> sections = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Student s : deploymentQueries.placed(coordinatorId, semesterId)) {
            if (s.getSubjectCode() != null && !s.getSubjectCode().isBlank()) sections.add(s.getSubjectCode().trim());
        }
        return new Filters(companyOptions, departments, List.copyOf(sections));
    }

    // ---------------------------------------------------------------------

    static boolean statusMatches(Student s, String status) {
        String st = s.getStatus() == null ? "" : s.getStatus().trim().toLowerCase(Locale.ROOT);
        return switch (status) {
            case "deployed" -> st.equals("deployed");
            case "completed" -> st.equals("completed");
            case "assigned" -> !DeploymentQueries.isDeployed(s);
            case "all" -> true;
            default -> DeploymentQueries.isDeployed(s);
        };
    }

    public static Row row(Student s) {
        Department d = s.getDepartment();
        Company c = d.getCompany();
        SupervisorResolver.Supervisor sup = SupervisorResolver.forDepartment(d);
        return new Row(s.getId(), s.getStudentNumber(), s.getFirstname(), s.getLastname(), s.getMiddleInitial(),
                s.getSubjectCode(), s.getYear(), s.getStatus(),
                c.getId(), c.getName(), d.getId(), SupervisorResolver.departmentLabel(d.getName()),
                c.getAddress(), c.getContactNumber(), c.getLocation(),
                sup.nameOrNull(), sup.positionOrNull(), editTarget(d),
                TrainingPeriod.from(s), TrainingPeriod.to(s), DeployDates.display(s));
    }

    /** Kung saan isusulat ang pagbabago ng supervisor: "department" o "company" (immediate supervisor) */
    public static String editTarget(Department d) {
        String source = SupervisorResolver.sourceOf(d);
        if (source.equals("company")) return "company";
        if (source.equals("none") && SupervisorResolver.isPlaceholderDepartment(d.getName())) return "company";
        return "department";
    }

    private static String haystack(Row r) {
        return String.join(" ", nz(r.studentNumber()), nz(r.lastname()), nz(r.firstname()), nz(r.subjectCode()),
                nz(r.companyName()), nz(r.departmentName()), nz(r.address()), nz(r.contactNumber()),
                nz(r.supervisorName()), nz(r.supervisorPosition()), nz(r.location())).toLowerCase(Locale.ROOT);
    }

    private static Comparator<Row> comparator(String sort, String dir) {
        Comparator<Row> byName = Comparator.comparing((Row r) -> nz(r.lastname()), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(r -> nz(r.firstname()), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Row::id);
        // Ang walang petsa ay laging nasa huli
        Comparator<Row> main = switch (sort == null ? "name" : sort) {
            case "company" -> Comparator.comparing((Row r) -> nz(r.companyName()), String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(r -> nz(r.departmentName()), String.CASE_INSENSITIVE_ORDER);
            case "started" -> Comparator.comparing(Row::startDate, Comparator.nullsLast(Comparator.naturalOrder()));
            case "ended" -> Comparator.comparing(Row::endDate, Comparator.nullsLast(Comparator.naturalOrder()));
            default -> byName;
        };
        if ("desc".equalsIgnoreCase(dir)) {
            main = switch (sort == null ? "name" : sort) {
                case "started" -> Comparator.comparing(Row::startDate, Comparator.nullsLast(Comparator.reverseOrder()));
                case "ended" -> Comparator.comparing(Row::endDate, Comparator.nullsLast(Comparator.reverseOrder()));
                default -> main.reversed();
            };
        }
        return main.thenComparing(byName);
    }

    private static String nz(String v) {
        return v == null ? "" : v.trim();
    }
}
