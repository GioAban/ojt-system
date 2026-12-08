package com.iodev.practicum.service;

import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.CompanyRepository;
import com.iodev.practicum.repository.DepartmentRepository;
import com.iodev.practicum.repository.DeploymentQueries;
import com.iodev.practicum.repository.StudentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Company information (Companies → Company information) at ang Excel/CSV nito: iisang listahan, iisang pagsasala.
 * Ang mga row ay galing sa DeploymentQueries (kasalukuyang company ng student), kaya pareho ang bilang sa
 * "Deployed students" ng Companies at sa Analytics. Walang hiwalay na table.
 * Batch 13: ayos sa anumang column (whitelist, hanggang dalawa), pangkat ayon sa company o department, at required
 * hours (mula sa program o custom) kasama ang Checked na oras.
 */
@Service
@Transactional(readOnly = true)
public class CompanyInfoListService {

    public static final Set<String> STATUSES = Set.of("deployed_completed", "deployed", "completed", "assigned", "all");
    public static final Set<String> GROUPS = Set.of("none", "company", "department");

    /** Isang row (isang student sa kasalukuyan niyang company) */
    public record Row(Long id, String studentNumber, String firstname, String lastname, String middleInitial,
                      String subjectCode, String year, String status,
                      Long companyId, String companyName, Long departmentId, String departmentName,
                      String address, String contactNumber, String location,
                      String supervisorName, String supervisorPosition, String supervisorEditTarget,
                      String startDate, String endDate, String deployedAt,
                      /* Batch 13: required hours ng student, saan galing ("program"/"custom"/null), ang sa program,
                         at ang Checked na oras (students.rendered_hours, gaya ng Dashboard) */
                      BigDecimal requiredHours, String requiredSource, BigDecimal programHours,
                      BigDecimal renderedHours,
                      /* Batch 16: Student.accountDisplay (REGISTERED, NOT_REGISTERED, IMPORTED, TEMPORARY, EXPIRED, DISABLED) */
                      String accountState,
                      /* Batch 16: Subject code (hal. C223-C224) */
                      String ojtSubjectCode,
                      /* Batch 29: null = lumang tinype na address */
                      AddressRules.View addressParts) {

        public Row(Long id, String studentNumber, String firstname, String lastname, String middleInitial,
                   String subjectCode, String year, String status,
                   Long companyId, String companyName, Long departmentId, String departmentName,
                   String address, String contactNumber, String location,
                   String supervisorName, String supervisorPosition, String supervisorEditTarget,
                   String startDate, String endDate, String deployedAt,
                   BigDecimal requiredHours, String requiredSource, BigDecimal programHours,
                   BigDecimal renderedHours) {
            this(id, studentNumber, firstname, lastname, middleInitial, subjectCode, year, status, companyId,
                    companyName, departmentId, departmentName, address, contactNumber, location, supervisorName,
                    supervisorPosition, supervisorEditTarget, startDate, endDate, deployedAt, requiredHours,
                    requiredSource, programHours, renderedHours, null, null, null);
        }

        /** Ang dating anyo (walang required hours) */
        public Row(Long id, String studentNumber, String firstname, String lastname, String middleInitial,
                   String subjectCode, String year, String status,
                   Long companyId, String companyName, Long departmentId, String departmentName,
                   String address, String contactNumber, String location,
                   String supervisorName, String supervisorPosition, String supervisorEditTarget,
                   String startDate, String endDate, String deployedAt) {
            this(id, studentNumber, firstname, lastname, middleInitial, subjectCode, year, status, companyId,
                    companyName, departmentId, departmentName, address, contactNumber, location, supervisorName,
                    supervisorPosition, supervisorEditTarget, startDate, endDate, deployedAt, null, null, null, null, null, null, null);
        }

        /** % ng required hours (0-100), hanggang 100 lang gaya ng Dashboard; null kapag walang required */
        public Double progress() {
            if (requiredHours == null || requiredHours.signum() <= 0) return null;
            BigDecimal done = renderedHours == null ? BigDecimal.ZERO : renderedHours.min(requiredHours);
            return Math.round(done.doubleValue() * 1000.0 / requiredHours.doubleValue()) / 10.0;
        }
    }

    /**
     * @param sort "name" (gamit ang dir) o "company:asc,department:desc" (hanggang dalawa)
     * @param group "none", "company" o "department"
     */
    public record Filter(String q, Long companyId, Long departmentId, String section, String status,
                         String sort, String dir, String group, String ojtSubjectCode) {
        public Filter(String q, Long companyId, Long departmentId, String section, String status,
                      String sort, String dir, String group) {
            this(q, companyId, departmentId, section, status, sort, dir, group, null);
        }

        public Filter(String q, Long companyId, Long departmentId, String section, String status,
                      String sort, String dir) {
            this(q, companyId, departmentId, section, status, sort, dir, null, null);
        }
    }

    public record Option(Long id, String name) {}

    public record DepartmentOption(Long id, Long companyId, String name) {}

    /** sections = mga Course code; subjectCodes (Batch 16) = mga Subject code ng mga student */
    public record Filters(List<Option> companies, List<DepartmentOption> departments, List<String> sections,
                          List<String> subjectCodes) {
        public Filters(List<Option> companies, List<DepartmentOption> departments, List<String> sections) {
            this(companies, departments, sections, List.of());
        }
    }

    /** Isang pangkat na makikita sa pahina: kabuuang bilang (sa lahat ng pahina) at kung nagsimula sa naunang pahina */
    public record Group(String key, String label, long rows, boolean startsBefore) {}

    /**
     * unplacedCount (Batch 15): mga student na wala pang company (hindi kailanman lumalabas dito).
     * hiddenByStatus: may company pero itinago ng Status filter.
     */
    public record Page(List<Row> rows, long total, int page, int size, Filters filters, List<Group> groups,
                       long unplacedCount, long hiddenByStatus) {}

    @Autowired private DeploymentQueries deploymentQueries;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private com.iodev.practicum.service.CompanyDepartments companyDepartments;
    @Autowired private StudentRepository studentRepository;

    // ---------------------------------------------------------------------
    // Whitelist ng ayos
    // ---------------------------------------------------------------------

    private static final Map<String, Function<Row, Comparable<?>>> SORT_FIELDS = new LinkedHashMap<>();

    static {
        SORT_FIELDS.put("name", r -> TableSort.text(nz(r.lastname()) + ", " + nz(r.firstname())));
        SORT_FIELDS.put("studentId", r -> TableSort.text(r.studentNumber()));
        SORT_FIELDS.put("code", r -> TableSort.text(r.subjectCode()));
        SORT_FIELDS.put("ojtSubjectCode", r -> TableSort.text(r.ojtSubjectCode()));
        // Batch 18: company lang (magkahiwalay ang parehong pangalan na magkaibang company); ang department ay sariling ayos
        SORT_FIELDS.put("company", r -> TableSort.text(r.companyName()) + "\u0001" + String.format("%012d", r.companyId()));
        SORT_FIELDS.put("address", r -> TableSort.text(r.address()));
        SORT_FIELDS.put("contact", r -> TableSort.text(r.contactNumber()));
        SORT_FIELDS.put("supervisor", r -> TableSort.text(r.supervisorName()));
        SORT_FIELDS.put("position", r -> TableSort.text(r.supervisorPosition()));
        SORT_FIELDS.put("started", Row::startDate);
        SORT_FIELDS.put("ended", Row::endDate);
        SORT_FIELDS.put("location", r -> TableSort.text(r.location()));
        SORT_FIELDS.put("department", r -> TableSort.text(r.departmentName()));
        SORT_FIELDS.put("status", r -> TableSort.text(r.status()));
        SORT_FIELDS.put("year", r -> TableSort.text(r.year()));
        SORT_FIELDS.put("deployedOn", Row::deployedAt);
        SORT_FIELDS.put("requiredHours", Row::requiredHours);
        SORT_FIELDS.put("hours", Row::renderedHours);
        SORT_FIELDS.put("progress", Row::progress);
    }

    public static final Set<String> SORTS = SORT_FIELDS.keySet();

    /** Panghuling ayos: pangalan, saka id (hindi nagbabago ang pahina) */
    private static final Comparator<Row> TIE = Comparator
            .comparing((Row r) -> TableSort.text(r.lastname()))
            .thenComparing(r -> TableSort.text(r.firstname()))
            .thenComparing(Row::id);

    // ---------------------------------------------------------------------

    /** Lahat ng tumutugma (para sa Excel, CSV at sa pahina) */
    public List<Row> rows(Long coordinatorId, Long semesterId, Filter f) {
        String status = f.status() == null || !STATUSES.contains(f.status()) ? "deployed_completed" : f.status();
        String q = f.q() == null ? "" : f.q().trim().toLowerCase(Locale.ROOT);
        String section = f.section() == null ? "" : f.section().trim();
        String subjectCode = f.ojtSubjectCode() == null ? "" : f.ojtSubjectCode().trim();

        List<Row> out = new ArrayList<>();
        List<Student> placed = deploymentQueries.placed(coordinatorId, semesterId);
        // Batch 17: mga company na may totoong department ("—" o "No department yet" para sa N/A)
        Set<Long> withDepartments = companyDepartments.withDepartments(
                placed.stream().map(s -> s.getDepartment().getCompany().getId()).toList());
        boolean noDepartmentYet = f.departmentId() != null && f.departmentId() == CompanyDepartments.NO_DEPARTMENT_YET_FILTER;
        for (Student s : placed) {
            if (!statusMatches(s, status)) continue;
            Department d = s.getDepartment();
            Company c = d.getCompany();
            if (f.companyId() != null && !c.getId().equals(f.companyId())) continue;
            if (noDepartmentYet) {
                if (!CompanyDepartments.isPlaceholder(d) || !withDepartments.contains(c.getId())) continue;
            } else if (f.departmentId() != null && !d.getId().equals(f.departmentId())) continue;
            if (!section.isEmpty() && !section.equalsIgnoreCase(nz(s.getSubjectCode()))) continue;
            if (!subjectCode.isEmpty() && !subjectCode.equalsIgnoreCase(nz(s.getOjtSubjectCode()))) continue;
            Row r = row(s, withDepartments.contains(c.getId()));
            if (!q.isEmpty() && !haystack(r).contains(q)) continue;
            out.add(r);
        }
        out.sort(comparator(f));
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
        return new Page(slice, all.size(), p, pageSize, filters(coordinatorId, semesterId),
                groups(all, from, slice.size(), group(f)),
                studentRepository.countUnplaced(coordinatorId, semesterId), hiddenByStatus(coordinatorId, semesterId, f));
    }

    /** Ilan ang may company pero hindi tugma sa Status filter (ang ibang filter ay hindi binibilang dito) */
    long hiddenByStatus(Long coordinatorId, Long semesterId, Filter f) {
        String status = f.status() == null || !STATUSES.contains(f.status()) ? "deployed_completed" : f.status();
        return deploymentQueries.placed(coordinatorId, semesterId).stream().filter(s -> !statusMatches(s, status)).count();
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
                        // Batch 17: ang N/A ay hindi department; "No department yet" sa ibaba ang para sa mga naiwan doon
                        .filter(d -> !CompanyDepartments.isPlaceholder(d))
                        .map(d -> new DepartmentOption(d.getId(), d.getCompany().getId(),
                                SupervisorResolver.departmentLabel(d.getName())))
                        .sorted(Comparator.comparing(DepartmentOption::name, String.CASE_INSENSITIVE_ORDER))
                        .toList();
        Set<String> sections = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Set<String> subjectCodes = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        List<Student> placed = deploymentQueries.placed(coordinatorId, semesterId);
        for (Student s : placed) {
            if (s.getSubjectCode() != null && !s.getSubjectCode().isBlank()) sections.add(s.getSubjectCode().trim());
            if (s.getOjtSubjectCode() != null && !s.getOjtSubjectCode().isBlank()) subjectCodes.add(s.getOjtSubjectCode().trim());
        }
        // Batch 17: "No department yet" kapag may student sa N/A ng company na may department na
        Set<Long> withDepartments = companyDepartments.withDepartments(
                placed.stream().map(s -> s.getDepartment().getCompany().getId()).toList());
        if (placed.stream().anyMatch(s -> CompanyDepartments.isPlaceholder(s.getDepartment())
                && withDepartments.contains(s.getDepartment().getCompany().getId()))) {
            List<DepartmentOption> withNone = new ArrayList<>(departments);
            withNone.add(0, new DepartmentOption(CompanyDepartments.NO_DEPARTMENT_YET_FILTER, null,
                    CompanyDepartments.NO_DEPARTMENT_YET));
            departments = withNone;
        }
        return new Filters(companyOptions, departments, List.copyOf(sections), List.copyOf(subjectCodes));
    }

    // ---------------------------------------------------------------------
    // Ayos at pangkat
    // ---------------------------------------------------------------------

    /** Batch 18: ang default na ayos ng Company information */
    public static final List<TableSort.Key> DEFAULT_KEYS = List.of(
            new TableSort.Key("company", false), new TableSort.Key("department", false));

    static String group(Filter f) {
        return f.group() == null || !GROUPS.contains(f.group()) ? "none" : f.group();
    }

    /** Ang mga susi: ang luma ("name" + dir) o ang bago ("company:asc,department:desc") */
    static List<TableSort.Key> keys(Filter f) {
        // Batch 18: default = Company, saka Department (A → Z)
        if (f.sort() == null || f.sort().isBlank()) return DEFAULT_KEYS;
        String sort = f.sort();
        if (!sort.contains(":") && !sort.contains(",")) {
            sort = sort.trim() + ":" + ("desc".equalsIgnoreCase(f.dir()) ? "desc" : "asc");
        }
        return TableSort.parse(List.of(sort), SORTS, DEFAULT_KEYS);
    }

    static Comparator<Row> comparator(Filter f) {
        Comparator<Row> main = TableSort.comparator(keys(f), SORT_FIELDS, TIE);
        // Sa pangkat: magkakatabi ang parehong company (o department), saka ang piniling ayos sa loob nito
        return switch (group(f)) {
            case "company" -> byCompany().thenComparing(main);
            case "department" -> byCompany()
                    .thenComparing((Row r) -> TableSort.text(r.departmentName()))
                    .thenComparing(Row::departmentId)
                    .thenComparing(main);
            default -> main;
        };
    }

    private static Comparator<Row> byCompany() {
        return Comparator.comparing((Row r) -> TableSort.text(r.companyName())).thenComparing(Row::companyId);
    }

    static String groupKey(Row r, String group) {
        return switch (group) {
            case "company" -> "c:" + r.companyId();
            case "department" -> "d:" + r.departmentId();
            default -> null;
        };
    }

    static String groupLabel(Row r, String group) {
        if (group.equals("department")) {
            String d = nz(r.departmentName());
            return d.isEmpty() || d.equalsIgnoreCase("N/A") ? nz(r.companyName()) : nz(r.companyName()) + " – " + d;
        }
        return nz(r.companyName());
    }

    /** Mga pangkat sa pahinang ito, na may kabuuang bilang sa lahat ng pahina */
    static List<Group> groups(List<Row> all, int from, int count, String group) {
        if (group.equals("none") || count == 0) return List.of();
        Map<String, Long> totals = new LinkedHashMap<>();
        for (Row r : all) totals.merge(groupKey(r, group), 1L, Long::sum);
        List<Group> out = new ArrayList<>();
        String prevKey = from > 0 ? groupKey(all.get(from - 1), group) : null;
        for (int i = from; i < from + count; i++) {
            Row r = all.get(i);
            String key = groupKey(r, group);
            if (out.stream().anyMatch(g -> g.key().equals(key))) continue;
            out.add(new Group(key, groupLabel(r, group), totals.get(key), i == from && key.equals(prevKey)));
        }
        return out;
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
        return row(s, false);
    }

    /** hasDepartments: kung may totoong department ang company (Batch 17: "—" o "No department yet" para sa N/A) */
    public static Row row(Student s, boolean hasDepartments) {
        Department d = s.getDepartment();
        Company c = d.getCompany();
        SupervisorResolver.Supervisor sup = SupervisorResolver.forDepartment(d);
        return new Row(s.getId(), s.getStudentNumber(), s.getFirstname(), s.getLastname(), s.getMiddleInitial(),
                s.getSubjectCode(), s.getYear(), s.getStatus(),
                c.getId(), c.getName(), d.getId(), CompanyDepartments.screenLabel(d, hasDepartments),
                c.getAddress(), c.getContactNumber(), c.getLocation(),
                sup.nameOrNull(), sup.positionOrNull(), editTarget(d),
                TrainingPeriod.from(s), TrainingPeriod.to(s), DeployDates.display(s),
                s.getTrainingDuration(), RequiredHoursService.sourceOf(s),
                RequiredHoursService.programHours(s.getCoordinator()),
                s.getRenderedHours() == null ? BigDecimal.ZERO : s.getRenderedHours(),
                s.accountDisplay(java.time.LocalDateTime.now()), s.getOjtSubjectCode(),
                AddressRules.view(c.getAddressParts(), c.getAddress()));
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
                nz(r.ojtSubjectCode()), nz(r.companyName()), nz(r.departmentName()), nz(r.address()), nz(r.contactNumber()),
                nz(r.supervisorName()), nz(r.supervisorPosition()), nz(r.location())).toLowerCase(Locale.ROOT);
    }

    private static String nz(String v) {
        return v == null ? "" : v.trim();
    }
}
