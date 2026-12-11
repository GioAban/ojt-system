package com.iodev.practicum.service;

import com.iodev.practicum.dto.CompanyManagementDtos.CompanyItem;
import com.iodev.practicum.dto.CompanyManagementDtos.DepartmentItem;
import com.iodev.practicum.dto.CompanyManagementDtos.NatureItem;
import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.repository.CompanyRepository;
import com.iodev.practicum.repository.DepartmentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Batch 13: Companies → "Company & department list". Isang row = isang department ng company (o ang company kapag
 * wala pang department). Bawat field ay sariling column.
 *
 * <p>Ang datos ay ang PAREHONG listahan ng Companies tab ({@code GET /coordinator/companies}): parehong filled,
 * deployed (Deployed + Completed, gaya ng Analytics at Dashboard) at MOA files. Dito lang ang pagsasala, ayos
 * (whitelist, sa Java, walang SQL na galing sa input), pangkat at pahina.</p>
 */
@Service
public class CompanyListingService {

    public static final Set<String> STATUSES = Set.of("active", "archived", "all");
    public static final Set<String> APPROVALS = Set.of("all", "approved", "pending");
    /** Batch 37: "none" = No slots yet (0 slots); ang 0 ay hindi Open at hindi Full */
    public static final Set<String> SLOTS = Set.of("all", "open", "full", "none");
    public static final Set<String> GROUPS = Set.of("none", "company");
    public static final List<Integer> SIZES = List.of(10, 20, 50, 100);

    @Autowired private CompanyInfoService companyInfoService;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private DepartmentRepository departmentRepository;

    public record Option(Long id, String name) {}

    /** Isang row: bawat field ay hiwalay (walang pinagsamang teksto) */
    public record Row(
            String key, Long companyId, Long departmentId,
            String company, Long natureId, String nature, String address, String location, String contact,
            String department, String approval,
            String supervisor, String position, String supervisorContact, String supervisorEmail,
            /* "department" o "company": saan galing ang supervisor na ipinapakita, at saan isusulat ang pagbabago */
            String supervisorFrom, String supervisorEditTarget, boolean supervisorMissing,
            String moaStart, String moaExpiration, int moaFiles,
            Integer slots, Long filled, Long deployed, List<String> skills,
            boolean companyArchived, boolean departmentArchived,
            /* Ilang student ang tatamaan ng pagbabago ng company (lahat ng may department dito) o ng department */
            long companyStudents, long departmentStudents,
            /* Deployed + Completed ng buong company (para sa pangkat) */
            long companyDeployed,
            List<Option> possibleDuplicateOf,
            /* Batch 14: araw bago matapos ang MOA (Asia/Manila; negatibo = lumipas na) at ang kalagayan */
            Integer moaDaysLeft, String moaState,
            /* Batch 29: null = lumang tinype na address */
            AddressRules.View addressParts) {}

    /**
     * @param moa "all", "expiring" o "expired" (Batch 14)
     * @param today petsa sa Asia/Manila (null = ngayon)
     * @param warningDays ilang araw bago matapos kapag dilaw na (setting ng coordinator)
     */
    public record Filter(String q, String status, Long natureId, String approval, String slots,
                         List<String> sort, String group, boolean duplicatesOnly,
                         String moa, LocalDate today, int warningDays) {
        public Filter(String q, String status, Long natureId, String approval, String slots,
                      List<String> sort, String group, boolean duplicatesOnly) {
            this(q, status, natureId, approval, slots, sort, group, duplicatesOnly, "all", null,
                    MoaStatus.DEFAULT_WARNING_DAYS);
        }

        LocalDate day() { return today == null ? MoaStatus.today() : today; }

        String moaFilter() { return moa == null || !MOA_FILTERS.contains(moa) ? "all" : moa; }
    }

    /** Batch 35: ang natureId na ibig sabihin ay "Not specified" (walang nature; ang mga id ay mula 1) */
    public static final long NO_NATURE = 0L;

    static boolean natureMatches(Long wanted, Long actual) {
        if (wanted == null) return true;
        if (wanted == NO_NATURE) return actual == null;
        return wanted.equals(actual);
    }

    public static final Set<String> MOA_FILTERS = Set.of("all", "expiring", "expired");

    /** Isang pangkat sa pahina: bilang ng department sa lahat ng pahina at deployed na students ng company */
    public record Group(String key, String label, long rows, long students, boolean startsBefore) {}

    /** today, moaWarningDays, moaExpiring, moaExpired: Batch 14 (bilang ng chip, sa kasalukuyang filter maliban sa MOA) */
    public record Page(List<Row> rows, long total, int page, int size, List<Group> groups, List<NatureItem> natures,
                       long duplicates, String today, int moaWarningDays, long moaExpiring, long moaExpired,
                       List<Match> matches) {}

    /**
     * Batch 36: isang company na tumutugma sa filter (lahat ng pahina, walang ulit), para sa "Select all N matching" at
     * sa bulk. Ang nature ay ang nakikita ng user (sinusuri ng server bago palitan).
     */
    public record Match(Long id, String name, Long natureId, String natureOther, boolean archived) {}

    static List<Match> matches(List<CompanyItem> companies, List<Row> rows) {
        Map<Long, CompanyItem> byId = new java.util.HashMap<>();
        for (CompanyItem c : companies) byId.put(c.id(), c);
        Map<Long, Match> out = new LinkedHashMap<>();
        for (Row r : rows) {
            CompanyItem c = byId.get(r.companyId());
            out.putIfAbsent(c.id(), new Match(c.id(), c.name(), c.natureId(), c.natureOther(), c.archived()));
        }
        return List.copyOf(out.values());
    }

    // ---------------------------------------------------------------------
    // Whitelist ng ayos
    // ---------------------------------------------------------------------

    private static final Map<String, Function<Row, Comparable<?>>> SORT_FIELDS = new LinkedHashMap<>();

    static {
        // Magkakatabi ang parehong company (kahit iba ang laki ng titik o espasyo; magkaibang id = magkahiwalay)
        SORT_FIELDS.put("company", r -> TableSort.text(r.company()) + "\u0001" + String.format("%012d", r.companyId()));
        SORT_FIELDS.put("nature", r -> TableSort.text(r.nature()));
        SORT_FIELDS.put("address", r -> TableSort.text(r.address()));
        SORT_FIELDS.put("location", r -> TableSort.text(r.location()));
        SORT_FIELDS.put("contact", r -> TableSort.text(r.contact()));
        SORT_FIELDS.put("department", r -> TableSort.text(r.department()));
        SORT_FIELDS.put("approval", r -> TableSort.text(r.approval()));
        SORT_FIELDS.put("supervisor", r -> TableSort.text(r.supervisor()));
        SORT_FIELDS.put("position", r -> TableSort.text(r.position()));
        SORT_FIELDS.put("supervisorContact", r -> TableSort.text(r.supervisorContact()));
        SORT_FIELDS.put("supervisorEmail", r -> TableSort.text(r.supervisorEmail()));
        SORT_FIELDS.put("moaStart", r -> date(r.moaStart()));
        SORT_FIELDS.put("moaExpiration", r -> date(r.moaExpiration()));
        SORT_FIELDS.put("moaFiles", r -> r.departmentId() == null ? null : r.moaFiles());
        SORT_FIELDS.put("slots", Row::slots);
        SORT_FIELDS.put("filled", Row::filled);
        SORT_FIELDS.put("deployed", Row::deployed);
        SORT_FIELDS.put("status", r -> r.companyArchived() || r.departmentArchived() ? "archived" : "active");
    }

    public static final Set<String> SORTS = SORT_FIELDS.keySet();

    public static final List<TableSort.Key> DEFAULT_SORT = List.of(
            new TableSort.Key("company", false), new TableSort.Key("department", false));

    /** Panghuling ayos: company, id ng company, department, id ng department (hindi nagpapalit-palit ang pahina) */
    private static final Comparator<Row> TIE = Comparator
            .comparing((Row r) -> TableSort.text(r.company()))
            .thenComparing(Row::companyId)
            .thenComparing(r -> TableSort.text(r.department()))
            .thenComparing(r -> r.departmentId() == null ? 0L : r.departmentId());

    // ---------------------------------------------------------------------

    /**
     * Lahat ng row na tumutugma, nakaayos.
     * @param companies ang listahan ng Companies tab (CompanyManagementController.list)
     */
    public List<Row> rows(List<CompanyItem> companies, Filter f) {
        String moa = f.moaFilter();
        List<Row> all = allRows(companies, f);
        if (moa.equals("all")) return all;
        return all.stream().filter(r -> moa.equals(r.moaState()) && !archived(r)).toList();
    }

    /** Lahat ng tumutugma maliban sa MOA filter (para sa bilang ng chip) */
    private List<Row> allRows(List<CompanyItem> companies, Filter f) {
        LocalDate today = f.day();
        int warn = f.warningDays();
        String status = f.status() == null || !STATUSES.contains(f.status()) ? "active" : f.status();
        String approval = f.approval() == null || !APPROVALS.contains(f.approval()) ? "all" : f.approval();
        String slots = f.slots() == null || !SLOTS.contains(f.slots()) ? "all" : f.slots();
        String q = f.q() == null ? "" : f.q().trim().toLowerCase(Locale.ROOT);

        Map<Long, List<Option>> duplicates = duplicates(companies);
        List<Row> out = new ArrayList<>();
        for (CompanyItem c : companies) {
            // Batch 35: natureId 0 = "Not specified" (walang nature)
            if (!natureMatches(f.natureId(), c.natureId())) continue;
            // Ang hiling na hindi pa approved ay nasa Company requests tab (gaya ng dati)
            List<DepartmentItem> visible = c.departments().stream()
                    .filter(d -> d.archived() || "approved".equalsIgnoreCase(d.status())).toList();
            if (!c.departments().isEmpty() && visible.isEmpty()) continue;
            List<Option> dupes = duplicates.getOrDefault(c.id(), List.of());
            if (f.duplicatesOnly() && dupes.isEmpty()) continue;

            if (visible.isEmpty()) {
                // Walang department (lumang datos bago ang Batch 37 backfill): walang slots, walang approval
                if (!approval.equals("all") || !(slots.equals("all") || slots.equals("none"))) continue;
                if (!statusOk(status, c.archived())) continue;
                Row r = row(c, null, dupes, today, warn);
                if (!q.isEmpty() && !haystack(r).contains(q)) continue;
                out.add(r);
                continue;
            }
            for (DepartmentItem d : visible) {
                if (!statusOk(status, c.archived() || d.archived())) continue;
                boolean approved = "approved".equalsIgnoreCase(d.status());
                if (approval.equals("approved") && !approved) continue;
                if (approval.equals("pending") && approved) continue;
                if (!slotsMatch(slots, d.slots(), d.filled())) continue;
                Row r = row(c, d, dupes, today, warn);
                if (!q.isEmpty() && !haystack(r).contains(q)) continue;
                out.add(r);
            }
        }
        out.sort(comparator(f));
        return out;
    }

    /** Batch 37: Open = may bakante; Full = may slots at puno na; No slots yet = 0 slots */
    static boolean slotsMatch(String filter, int slots, long filled) {
        return switch (filter) {
            case "open" -> slots > 0 && filled < slots;
            case "full" -> slots > 0 && filled >= slots;
            case "none" -> slots <= 0;
            default -> true;
        };
    }

    public Page page(List<CompanyItem> companies, List<NatureItem> natures, Filter f, int page, int size) {
        int pageSize = SIZES.contains(size) ? size : 20;
        List<Row> unfiltered = allRows(companies, f);
        String moa = f.moaFilter();
        List<Row> all = moa.equals("all") ? unfiltered
                : unfiltered.stream().filter(r -> moa.equals(r.moaState()) && !archived(r)).toList();
        int last = Math.max(0, (all.size() - 1) / pageSize);
        int p = Math.min(Math.max(1, page), last + 1);
        int from = (p - 1) * pageSize;
        List<Row> slice = from >= all.size() ? List.of() : all.subList(from, Math.min(all.size(), from + pageSize));
        long dupes = duplicates(companies).size();
        // Bilang ng chip: aktibong row lang (ang naka-archive ay walang kulay)
        long expiring = unfiltered.stream().filter(r -> MoaStatus.EXPIRING.equals(r.moaState()) && !archived(r)).count();
        long expired = unfiltered.stream().filter(r -> MoaStatus.EXPIRED.equals(r.moaState()) && !archived(r)).count();
        return new Page(slice, all.size(), p, pageSize, groups(all, from, slice.size(), group(f)), natures, dupes,
                f.day().toString(), f.warningDays(), expiring, expired, matches(companies, all));
    }

    private static boolean archived(Row r) {
        return r.companyArchived() || r.departmentArchived();
    }

    // ---------------------------------------------------------------------
    // Ayos at pangkat
    // ---------------------------------------------------------------------

    static String group(Filter f) {
        return f.group() == null || !GROUPS.contains(f.group()) ? "none" : f.group();
    }

    static Comparator<Row> comparator(Filter f) {
        List<TableSort.Key> keys = TableSort.parse(f.sort(), SORTS, DEFAULT_SORT);
        Comparator<Row> main = TableSort.comparator(keys, SORT_FIELDS, TIE);
        if (group(f).equals("company")) {
            // Pangkat: magkakatabi ang company (A-Z), saka ang piniling ayos sa loob
            return Comparator.comparing((Row r) -> TableSort.text(r.company())).thenComparing(Row::companyId)
                    .thenComparing(main);
        }
        return main;
    }

    static List<Group> groups(List<Row> all, int from, int count, String group) {
        if (!group.equals("company") || count == 0) return List.of();
        Map<Long, Long> totals = new LinkedHashMap<>();
        for (Row r : all) totals.merge(r.companyId(), 1L, Long::sum);
        List<Group> out = new ArrayList<>();
        Long prev = from > 0 ? all.get(from - 1).companyId() : null;
        for (int i = from; i < from + count; i++) {
            Row r = all.get(i);
            String key = "c:" + r.companyId();
            if (out.stream().anyMatch(g -> g.key().equals(key))) continue;
            out.add(new Group(key, r.company(), totals.get(r.companyId()), r.companyDeployed(),
                    i == from && r.companyId().equals(prev)));
        }
        return out;
    }

    // ---------------------------------------------------------------------
    // Mga row
    // ---------------------------------------------------------------------

    static Row row(CompanyItem c, DepartmentItem d, List<Option> dupes) {
        return row(c, d, dupes, MoaStatus.today(), MoaStatus.DEFAULT_WARNING_DAYS);
    }

    static Row row(CompanyItem c, DepartmentItem d, List<Option> dupes, LocalDate today, int warningDays) {
        Integer daysLeft = d == null ? null : MoaStatus.daysLeft(d.moaExpiration(), today);
        // Ang supervisor na ipinapakita: gaya ng SupervisorResolver.forDepartment (N/A na department → sa company)
        boolean ownBlank = d == null || blank(d.supervisorFullname());
        boolean companyBlank = blank(c.supervisorName());
        boolean placeholder = d == null || SupervisorResolver.isPlaceholderDepartment(d.name());
        String from;
        if (placeholder) from = !companyBlank ? "company" : !ownBlank ? "department" : null;
        else from = !ownBlank ? "department" : !companyBlank ? "company" : null;
        boolean fromDept = "department".equals(from);
        String editTarget = fromDept || (from == null && !placeholder) ? "department" : "company";

        String supervisor = fromDept ? d.supervisorFullname() : from == null ? null : c.supervisorName();
        String position = fromDept ? d.supervisorPosition() : from == null ? null : c.supervisorPosition();
        String contact = fromDept ? d.supervisorContactNumber() : from == null ? null : c.supervisorContactNumber();
        String email = fromDept ? d.supervisorEmail() : from == null ? null : c.supervisorEmail();
        // Batch 28: ang pangalan lang ang kailangan; ang posisyon, contact number at email ay opsyonal
        boolean missing = blank(c.supervisorName());

        return new Row(
                d == null ? "c-" + c.id() : "d-" + d.id(), c.id(), d == null ? null : d.id(),
                c.name(), c.natureId(), c.nature(), c.address(), c.location(), c.contactNumber(),
                d == null ? null : SupervisorResolver.departmentLabel(d.name()),
                d == null ? null : d.status() == null ? null : d.status().toLowerCase(Locale.ROOT),
                supervisor, position, contact, email, from, editTarget, missing,
                d == null ? null : d.moaStart(), d == null ? null : d.moaExpiration(),
                d == null ? 0 : d.moaFiles().size(),
                d == null ? null : d.slots(), d == null ? null : d.filled(), d == null ? null : d.deployed(),
                c.skills(), c.archived(), d != null && d.archived(),
                c.placed(), d == null ? 0 : d.filled(), c.deployed(), dupes,
                daysLeft, MoaStatus.state(daysLeft, warningDays), c.addressParts());
    }

    /** Mga company na maaaring iisa (CompanyMatch.similar, gaya ng pag-detect sa hiling); hindi pinagsasama */
    static Map<Long, List<Option>> duplicates(List<CompanyItem> companies) {
        Map<Long, List<Option>> out = new LinkedHashMap<>();
        for (CompanyItem a : companies) {
            for (CompanyItem b : companies) {
                if (a.id().equals(b.id())) continue;
                if (CompanyMatch.similar(a.name(), b.name())) {
                    out.computeIfAbsent(a.id(), k -> new ArrayList<>()).add(new Option(b.id(), b.name()));
                }
            }
        }
        return out;
    }

    private static boolean statusOk(String status, boolean archived) {
        return status.equals("all") || (status.equals("active") ? !archived : archived);
    }

    private static String haystack(Row r) {
        return String.join(" ", nz(r.company()), nz(r.address()), nz(r.location()), nz(r.nature()),
                nz(r.contact()), nz(r.department()), nz(r.supervisor()), nz(r.position()),
                nz(r.supervisorEmail())).toLowerCase(Locale.ROOT);
    }

    private static boolean blank(String v) {
        return v == null || v.isBlank() || v.trim().equalsIgnoreCase("N/A");
    }

    static LocalDate date(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.trim().length() >= 10 ? raw.trim().substring(0, 10) : raw.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String nz(String v) {
        return v == null ? "" : v.trim();
    }

    // ---------------------------------------------------------------------
    // Pagbabago ng isang cell (mga field na wala sa CompanyInfoService)
    // ---------------------------------------------------------------------

    /**
     * Ang kasalukuyang halaga ng isang field (para sa pagsusuri kung may nagbago na bago ang pag-save).
     * @return null kapag hindi kilala ang field
     */
    public static String current(String target, Object entity, String field) {
        if (entity instanceof Company c && "company".equals(target)) {
            return switch (field) {
                case "name" -> c.getName();
                case "address" -> c.getAddress();
                case "location" -> c.getLocation();
                case "contactNumber" -> c.getContactNumber();
                default -> null;
            };
        }
        if (entity instanceof Company c && "companySupervisor".equals(target)) {
            return switch (field) {
                case "supervisorName" -> c.getImsupFullname();
                case "supervisorPosition" -> c.getImsupPosition();
                case "supervisorContactNumber" -> c.getImsupContactNumber();
                case "supervisorEmail" -> c.getImsupEmail();
                default -> null;
            };
        }
        if (entity instanceof Department d) {
            return switch (field) {
                case "name" -> d.getName();
                case "supervisorName" -> d.getSupervisorFullname();
                case "supervisorPosition" -> d.getSupervisorPosition();
                case "supervisorContactNumber" -> d.getSupervisorContactNumber();
                case "supervisorEmail" -> d.getSupervisorEmail();
                case "moaStart" -> d.getMoaStart();
                case "moaExpiration" -> d.getMoaExpiration();
                case "slots" -> d.getSlots() == null ? null : String.valueOf(d.getSlots());
                default -> null;
            };
        }
        return null;
    }

    /** Pareho ba ang nakita ng user at ang nasa system (pareho ang paglilinis; "N/A" = blangko) */
    public static boolean sameValue(String stored, String seen) {
        return norm(stored).equals(norm(seen));
    }

    private static String norm(String v) {
        String s = v == null ? "" : v.trim().replaceAll("\\s+", " ");
        return s.equalsIgnoreCase("N/A") ? "" : s;
    }

    /** Ang mga field ng company na dumadaan sa iisang tseke ng CompanyInfoService */
    public static final Set<String> COMPANY_FIELDS = Set.of("name", "address", "location", "contactNumber");
    public static final Set<String> COMPANY_SUPERVISOR_FIELDS =
            Set.of("supervisorName", "supervisorPosition", "supervisorContactNumber", "supervisorEmail");
    public static final Set<String> DEPARTMENT_FIELDS = Set.of("name", "supervisorName", "supervisorPosition",
            "supervisorContactNumber", "supervisorEmail", "moaStart", "moaExpiration", "slots");

    /** Ilang student ang nasa lahat ng department ng company (para sa "Applies to N students") */
    public long companyStudents(Company c) {
        return companyInfoService.countStudents(departmentRepository.findAllByCompanyIds(List.of(c.getId())));
    }

    /** Company: lahat ay dumadaan sa CompanyInfoService (parehong tuntunin ng Company information at mga report) */
    public PreparedChange checkCompany(Company c, String field, String value) {
        return companyInfoService.checkCompany(c, field, value);
    }

    /** Immediate supervisor ng company: pangalan/posisyon sa CompanyInfoService; contact/email dito (Batch 28: opsyonal) */
    public PreparedChange checkCompanySupervisor(Company c, String field, String raw) {
        if (field.equals("supervisorName") || field.equals("supervisorPosition")) {
            return companyInfoService.checkCompanySupervisor(c, field, raw, null);
        }
        long affected = companyInfoService.countStudents(departmentRepository.findAllByCompanyIds(List.of(c.getId())));
        if (field.equals("supervisorContactNumber")) {
            // Batch 28: opsyonal; ang blangko ay NULL
            String v = SupervisorResolver.cleanContact(raw);
            String problem = SupervisorResolver.companyContactProblem(v);
            if (problem != null) throw ActionException.bad(problem);
            return change("Immediate supervisor contact number", c.getImsupContactNumber(), v, affected,
                    () -> { c.setImsupContactNumber(v.isEmpty() ? null : v); companyRepository.save(c); });
        }
        if (field.equals("supervisorEmail")) {
            // Batch 28: opsyonal; ang blangko ay NULL, ang may laman ay sinusuri
            String v = SupervisorResolver.clean(raw).toLowerCase();
            String error = SupervisorResolver.validate(null, null, null, v, "immediate supervisor");
            if (error != null) throw ActionException.bad("Enter a valid email address.");
            return change("Immediate supervisor email", c.getImsupEmail(), v, affected,
                    () -> { c.setImsupEmail(v.isEmpty() ? null : v); companyRepository.save(c); });
        }
        throw ActionException.bad("That field can't be edited here.");
    }

    /** Department: pangalan at supervisor (pangalan/posisyon) sa CompanyInfoService; ang iba ay dito */
    public PreparedChange checkDepartment(Department d, String field, String raw) {
        if (field.equals("name") || field.equals("supervisorName") || field.equals("supervisorPosition")) {
            return companyInfoService.checkDepartment(d, field, raw, null);
        }
        long affected = companyInfoService.countStudents(List.of(d));
        switch (field) {
            case "supervisorContactNumber" -> {
                String v = SupervisorResolver.cleanContact(raw);
                if (v.length() > SupervisorResolver.CONTACT_MAX) throw ActionException.bad(SupervisorResolver.CONTACT_TOO_LONG);
                return change("Supervisor contact number", d.getSupervisorContactNumber(), v, affected,
                        () -> { d.setSupervisorContactNumber(v.isEmpty() ? null : v); departmentRepository.save(d); });
            }
            case "supervisorEmail" -> {
                String v = SupervisorResolver.clean(raw);
                String error = SupervisorResolver.validate(null, null, null, v, "supervisor");
                if (error != null) throw ActionException.bad(error);
                return change("Supervisor email", d.getSupervisorEmail(), v, affected,
                        () -> { d.setSupervisorEmail(v.isEmpty() ? null : v); departmentRepository.save(d); });
            }
            case "moaStart", "moaExpiration" -> {
                boolean isStart = field.equals("moaStart");
                LocalDate value = parseMoa(raw, isStart ? "MOA start date" : "MOA expiration date");
                LocalDate start = isStart ? value : date(d.getMoaStart());
                LocalDate end = isStart ? date(d.getMoaExpiration()) : value;
                if (start != null && end != null && end.isBefore(start)) {
                    throw ActionException.bad("The MOA expiration can't be before its start date.");
                }
                String v = value == null ? "" : value.toString();
                String old = isStart ? d.getMoaStart() : d.getMoaExpiration();
                return change(isStart ? "MOA start" : "MOA expiration", old, v, affected, () -> {
                    if (isStart) d.setMoaStart(v.isEmpty() ? null : v);
                    else d.setMoaExpiration(v.isEmpty() ? null : v);
                    departmentRepository.save(d);
                });
            }
            case "slots" -> {
                int slots;
                try {
                    slots = Integer.parseInt(raw == null ? "" : raw.trim());
                } catch (NumberFormatException e) {
                    throw ActionException.bad("Slots must be a number from 1 to 500.");
                }
                if (slots < 1 || slots > 500) throw ActionException.bad("Slots must be a number from 1 to 500.");
                if (slots < affected) {
                    throw ActionException.bad("This department already has " + affected
                            + " student(s) placed. Slots can't be lower than that.");
                }
                String old = d.getSlots() == null ? "" : String.valueOf(d.getSlots());
                return change("Slots", old, String.valueOf(slots), affected,
                        () -> { d.setSlots(slots); departmentRepository.save(d); });
            }
            default -> throw ActionException.bad("That field can't be edited here.");
        }
    }

    private static LocalDate parseMoa(String raw, String label) {
        if (raw == null || raw.isBlank()) return null;
        try {
            LocalDate date = LocalDate.parse(raw.trim());
            if (date.getYear() < 2000 || date.getYear() > 2100) {
                throw ActionException.bad(label + " must be between the years 2000 and 2100.");
            }
            return date;
        } catch (DateTimeParseException e) {
            throw ActionException.bad(label + " must look like 2026-10-30.");
        }
    }

    private static PreparedChange change(String label, String old, String value, long affected, Runnable write) {
        String o = old == null ? "" : old.trim();
        if (o.equals(value)) return new PreparedChange(label, o, value, affected, null);
        return new PreparedChange(label, o, value, affected, write);
    }
}
