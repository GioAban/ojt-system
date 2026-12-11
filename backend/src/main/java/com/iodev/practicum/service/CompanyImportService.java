package com.iodev.practicum.service;

import com.iodev.practicum.model.*;
import com.iodev.practicum.service.CompanyImportRules.Checked;
import com.iodev.practicum.service.CompanyImportRules.Existing;
import com.iodev.practicum.service.CompanyImportRules.Nature;
import com.iodev.practicum.service.CompanyImportRules.Row;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;

/**
 * Batch 35: import ng listahan ng company (HTE) ng coordinator.
 * - read: binabasa ang file (walang sine-save); ibinabalik ang mga row na nilinis, ang mga nature at ang mga company na
 *   nasa semester na (para sa duplicate) para masuri ng browser habang ine-edit.
 * - commit: hanggang CHUNK na row; bawat isa ay sariling transaction. Laging sinusuri ulit (CompanyImportRules), hindi
 *   pinagkakatiwalaan ang status ng browser. Ang import_id ay para hindi madoble kapag inulit ang chunk.
 * Ang company ay sa coordinator na naka-sign in (JWT) at sa piniling semester; laging may N/A na department (Batch 37),
 * gaya ng Add company → "No"; ang slots ay 0 kapag blangko. Ang address ay tinype (walang bahagi-bahagi), kaya
 * lumalabas ang "Update address".
 */
@Service
public class CompanyImportService {

    public record ReadResult(String fileName, String sheetName, List<String> headers, List<List<String>> samples,
                             Map<String, Integer> mapping, List<String> unmatched, boolean needsMapping, boolean ansi,
                             String warning, int totalRows, List<Row> rows, List<Nature> natures, List<Existing> existing) {}

    public record CommitRequest(Long semesterId, String importId, List<Row> rows) {}

    public record CommitItem(int line, String name, String result, Long companyId, String reason) {}

    public record CommitResult(List<CommitItem> results, int created, int skipped, int failed) {}

    public static final String CREATED = "CREATED";
    public static final String SKIPPED = "SKIPPED";
    public static final String FAILED = "FAILED";

    @PersistenceContext private EntityManager em;
    private final TransactionTemplate tx;

    public CompanyImportService(PlatformTransactionManager transactionManager) {
        this.tx = new TransactionTemplate(transactionManager);
    }

    // ---------------------------------------------------------------- read

    public ReadResult read(Coordinator coordinator, Long semesterId, String fileName, byte[] bytes,
                           Map<String, Integer> chosenMapping) {
        if (semesterId == null || em.find(Semester.class, semesterId) == null) throw ActionException.bad("Choose a semester first.");
        CompanyImportFiles.Table table = CompanyImportFiles.read(fileName, bytes);
        List<List<String>> all = table.rows();

        int headerAt = -1;
        for (int i = 0; i < all.size(); i++) {
            if (!CompanyImportFiles.blankRow(all.get(i))) { headerAt = i; break; }
        }
        if (headerAt < 0) throw ActionException.bad("The file has no rows.");
        List<String> headers = new ArrayList<>();
        for (String h : all.get(headerAt)) headers.add(CompanyImportRules.clean(h));
        while (!headers.isEmpty() && headers.get(headers.size() - 1).isEmpty()) headers.remove(headers.size() - 1);
        if (headers.size() > CompanyImportRules.MAX_COLS) {
            throw ActionException.bad("This file has " + headers.size() + " columns. The limit is "
                    + CompanyImportRules.MAX_COLS + ". Keep only the company columns.");
        }

        List<int[]> lines = new ArrayList<>();
        List<List<String>> data = new ArrayList<>();
        for (int i = headerAt + 1; i < all.size(); i++) {
            List<String> cells = new ArrayList<>(all.get(i));
            if (CompanyImportFiles.blankRow(cells)) continue;
            while (cells.size() < headers.size()) cells.add("");
            if (cells.size() > headers.size()) cells = new ArrayList<>(cells.subList(0, headers.size()));
            data.add(cells);
            lines.add(new int[]{i + 1});
        }
        if (data.isEmpty()) throw ActionException.bad("The file has a header row but no companies.");
        if (data.size() > CompanyImportRules.MAX_ROWS) {
            throw ActionException.bad("This file has " + data.size() + " company rows. The limit is "
                    + CompanyImportRules.MAX_ROWS + " per file. Split it into two files.");
        }

        Map<String, Integer> mapping = new LinkedHashMap<>();
        List<String> unmatched = new ArrayList<>();
        if (chosenMapping != null && !chosenMapping.isEmpty()) {
            for (Map.Entry<String, Integer> e : chosenMapping.entrySet()) {
                if (CompanyImportRules.FIELDS.contains(e.getKey()) && e.getValue() != null
                        && e.getValue() >= 0 && e.getValue() < headers.size() && !mapping.containsValue(e.getValue())) {
                    mapping.put(e.getKey(), e.getValue());
                }
            }
        } else {
            for (int c = 0; c < headers.size(); c++) {
                String field = CompanyImportRules.fieldOf(headers.get(c));
                if (field != null) {
                    if (!mapping.containsKey(field)) mapping.put(field, c);
                } else if (!CompanyImportRules.ignoredHeader(headers.get(c))) {
                    unmatched.add(headers.get(c));
                }
            }
        }
        boolean needsMapping = !mapping.keySet().containsAll(CompanyImportRules.REQUIRED);

        List<Nature> natures = natures();
        List<Row> rows = new ArrayList<>();
        if (!needsMapping) {
            for (int i = 0; i < data.size(); i++) {
                List<String> cells = data.get(i);
                String natureText = CompanyImportRules.value(cell(cells, mapping, "nature"));
                Long natureId = CompanyImportRules.matchNature(natureText, natures);
                rows.add(new Row(lines.get(i)[0], value(cells, mapping, "name"), value(cells, mapping, "address"),
                        value(cells, mapping, "supervisorName"), value(cells, mapping, "supervisorPosition"),
                        value(cells, mapping, "contactNumber"), natureId, natureId == null ? natureText : "",
                        "", value(cells, mapping, "slots"), value(cells, mapping, "supervisorContact"),
                        value(cells, mapping, "supervisorEmail"), false, false, false,
                        value(cells, mapping, "moaStart"), value(cells, mapping, "moaExpiration")));
            }
        }
        // Ang halimbawang row ng template (naiwan ng coordinator) ay hindi kasama: hindi ito tunay na company
        List<Integer> sampleLines = new ArrayList<>();
        rows.removeIf(r -> {
            boolean sample = CompanyImportRules.isTemplateSample(r.name(), r.address());
            if (sample) sampleLines.add(r.line());
            return sample;
        });
        if (!needsMapping && rows.isEmpty()) {
            throw ActionException.bad("The file has only the template's sample row. Replace it with your companies.");
        }
        List<String> notes = new ArrayList<>();
        if (table.ansi()) notes.add(CompanyImportFiles.ANSI_WARNING);
        if (!sampleLines.isEmpty()) notes.add("The template's sample row (line " + sampleLines.get(0) + ") was left out.");

        List<List<String>> samples = new ArrayList<>();
        for (int i = 0; i < Math.min(3, data.size()); i++) {
            List<String> s = new ArrayList<>();
            for (String v : data.get(i)) s.add(CompanyImportRules.clean(v));
            samples.add(s);
        }
        return new ReadResult(fileName == null ? "" : fileName.trim(), table.sheetName(), headers, samples, mapping,
                unmatched, needsMapping, table.ansi(), notes.isEmpty() ? null : String.join(" ", notes),
                data.size(), rows, natures, existing(coordinator.getId(), semesterId));
    }

    private static String cell(List<String> cells, Map<String, Integer> mapping, String field) {
        Integer c = mapping.get(field);
        return c == null || c >= cells.size() ? "" : cells.get(c);
    }

    private static String value(List<String> cells, Map<String, Integer> mapping, String field) {
        String v = CompanyImportRules.value(cell(cells, mapping, field));
        return v.length() > 1000 ? v.substring(0, 1000) : v;
    }

    /** Mga nature na hindi archived, ayon sa pangalan */
    public List<Nature> natures() {
        return em.createQuery("select n from CompanyNature n where n.isArchived = false order by n.name", CompanyNature.class)
                .getResultList().stream().map(n -> new Nature(n.getId(), n.getName())).toList();
    }

    /** Mga company ng coordinator sa semester (kasama ang archived; hindi ang hiling na hindi pa approved) */
    public List<Existing> existing(Long coordinatorId, Long semesterId) {
        return em.createQuery("select c from Company c where c.coordinator.id = :c and c.semester.id = :s", Company.class)
                .setParameter("c", coordinatorId).setParameter("s", semesterId).getResultList().stream()
                .filter(c -> !c.isHiddenRequest())
                .map(c -> new Existing(c.getId(), c.getName(), Boolean.TRUE.equals(c.getIsArchived())))
                .toList();
    }

    // ---------------------------------------------------------------- commit

    public CommitResult commit(Coordinator coordinator, CommitRequest r) {
        if (r == null || r.semesterId() == null) throw ActionException.bad("Choose a semester first.");
        Semester semester = em.find(Semester.class, r.semesterId());
        if (semester == null) throw ActionException.bad("Choose a semester first.");
        if (Boolean.TRUE.equals(semester.getIsArchived())) throw new SemesterArchivedException();
        String importId = r.importId() == null ? "" : r.importId().trim().replaceAll("[^A-Za-z0-9\\-]", "");
        if (importId.length() > 36) importId = importId.substring(0, 36);
        if (importId.isEmpty()) importId = UUID.randomUUID().toString();
        List<Row> rows = r.rows() == null ? List.of() : r.rows();
        List<Row> now = rows.size() > CompanyImportRules.CHUNK ? rows.subList(0, CompanyImportRules.CHUNK) : rows;

        List<Nature> natures = natures();
        List<Existing> existing = new ArrayList<>(existing(coordinator.getId(), semester.getId()));
        Map<String, Long> imported = importedHere(coordinator.getId(), semester.getId(), importId);

        List<CommitItem> results = new ArrayList<>();
        int created = 0, skipped = 0, failed = 0;
        for (Row row : now) {
            int line = row.line() == null ? 0 : row.line();
            String name = CompanyImportRules.value(row.name());
            Long already = imported.get(CompanyImportRules.exactKey(name));
            if (already != null) {
                skipped++;
                results.add(new CommitItem(line, name, SKIPPED, already, "Already imported."));
                continue;
            }
            Checked c = CompanyImportRules.check(List.of(row), existing, natures).get(0);
            if (!CompanyImportRules.READY.equals(c.status())) {
                failed++;
                results.add(new CommitItem(line, name, FAILED, null, c.firstText()));
                continue;
            }
            try {
                final String iid = importId;
                Long id = tx.execute(s -> create(coordinator.getId(), semester.getId(), row, iid));
                created++;
                existing.add(new Existing(id, name, false));
                results.add(new CommitItem(line, name, CREATED, id, null));
            } catch (RuntimeException e) {
                failed++;
                results.add(new CommitItem(line, name, FAILED, null, "Couldn't save this row. Check it and try again."));
            }
        }
        for (int i = CompanyImportRules.CHUNK; i < rows.size(); i++) {
            Row x = rows.get(i);
            failed++;
            results.add(new CommitItem(x.line() == null ? 0 : x.line(), CompanyImportRules.value(x.name()), FAILED, null,
                    "Not processed (max " + CompanyImportRules.CHUNK + " per request)."));
        }
        return new CommitResult(results, created, skipped, failed);
    }

    /** Mga nagawa na ng parehong import (inulit ang chunk dahil naputol ang koneksyon): exactKey → id */
    private Map<String, Long> importedHere(Long coordinatorId, Long semesterId, String importId) {
        Map<String, Long> out = new HashMap<>();
        for (Company c : em.createQuery("select c from Company c where c.coordinator.id = :c and c.semester.id = :s "
                        + "and c.importId = :i", Company.class)
                .setParameter("c", coordinatorId).setParameter("s", semesterId).setParameter("i", importId).getResultList()) {
            out.put(CompanyImportRules.exactKey(c.getName()), c.getId());
        }
        return out;
    }

    private Long create(Long coordinatorId, Long semesterId, Row r, String importId) {
        String name = CompanyImportRules.value(r.name());
        // Suriin ulit sa loob ng transaction (baka may nagdagdag habang nag-i-import); sa Java, walang collation
        String exact = CompanyImportRules.exactKey(name);
        for (Existing e : existing(coordinatorId, semesterId)) {
            if (!e.archived() && CompanyImportRules.exactKey(e.name()).equals(exact)) throw new IllegalStateException("taken");
        }
        CompanyNature nature = r.natureId() == null ? null : em.find(CompanyNature.class, r.natureId());
        Company c = new Company();
        c.setCoordinator(em.getReference(Coordinator.class, coordinatorId));
        c.setSemester(em.getReference(Semester.class, semesterId));
        c.setName(name);
        // Tinype na buong address (AddressRules TEXT): walang bahagi-bahagi, kaya may "Update address"
        c.setAddress(CompanyImportRules.value(r.address()));
        c.setAddressParts(null);
        c.setLocation(null);
        c.setContactNumber(SupervisorResolver.cleanContactOrNull(CompanyImportRules.value(r.contactNumber())));
        c.setImsupFullname(CompanyImportRules.value(r.supervisorName()));
        c.setImsupPosition(emptyToNull(CompanyImportRules.value(r.supervisorPosition())));
        c.setImsupContactNumber(SupervisorResolver.cleanContactOrNull(CompanyImportRules.value(r.supervisorContact())));
        c.setImsupEmail(SupervisorResolver.emailOrNull(CompanyImportRules.value(r.supervisorEmail())));
        c.setNature(nature);
        c.setNatureOther(CompanyNatures.storedOther(nature, r.natureOther()));
        c.setIsArchived(false);
        c.setImportId(importId);
        em.persist(c);

        Integer slots = CompanyImportRules.slotsOf(r.slots());
        // Batch 37: laging may N/A na department (approved), gaya ng Add company → "No departments", para agad na
        // mababago ang MOA, signed MOA files, slots at status. Walang slots = 0 ("No slots yet"; itatanong sa Deploy).
        Department na = new Department();
        na.setCompany(c);
        na.setName("N/A");
        na.setSupervisorFullname("");
        na.setSupervisorPosition("");
        na.setSupervisorContactNumber("");
        na.setSupervisorEmail("");
        na.setSlots(slots == null ? 0 : slots);
        na.setStatus("approved");
        na.setIsArchived(false);
        // Batch 37 (c): ang MOA dates ng file (nasuri na ng check: Ready lang ang dumarating dito)
        na.setMoaStart(CompanyImportRules.moaDate(r.moaStart(), "MOA start date").iso());
        na.setMoaExpiration(CompanyImportRules.moaDate(r.moaExpiration(), "MOA expiration date").iso());
        em.persist(na);
        em.flush();
        return c.getId();
    }

    private static String emptyToNull(String v) {
        return v == null || v.isEmpty() ? null : v;
    }
}
