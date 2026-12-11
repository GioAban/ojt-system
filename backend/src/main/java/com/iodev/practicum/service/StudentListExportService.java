package com.iodev.practicum.service;

import com.iodev.practicum.dto.StudentManagementDtos.StudentRow;
import com.iodev.practicum.service.excel.CsvWriter;
import com.iodev.practicum.service.excel.TableSheet;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * Batch 18: Excel at CSV ng Students list. Ang mga column ay ang nakikita sa screen (o lahat), sa parehong ayos at
 * parehong pangalan ng susi ng browser (components/students/listColumns.ts). Ang mga row ay ang ibinigay na ayos.
 * CSV: UTF-8 na may BOM at laban sa formula injection (CsvWriter / SafeText); Excel: TableSheet.
 */
@Service
public class StudentListExportService {

    /** Pinakamaraming row sa isang export */
    public static final int MAX_ROWS = 5000;

    private record Column(String header, int width, boolean wrap, BiFunction<Integer, StudentRow, Object> value) {}

    private static final Map<String, Column> COLUMNS = new LinkedHashMap<>();

    static {
        COLUMNS.put("num", new Column("#", 5, false, (i, r) -> i));
        COLUMNS.put("studentNumber", new Column("Student ID", 14, false, (i, r) -> r.studentNumber()));
        COLUMNS.put("lastname", new Column("Last name", 18, true, (i, r) -> r.lastname()));
        COLUMNS.put("firstname", new Column("First name", 18, true, (i, r) -> r.firstname()));
        COLUMNS.put("middleInitial", new Column("M.I.", 6, false, (i, r) -> r.middleInitial()));
        COLUMNS.put("gender", new Column("Sex at birth", 12, false, (i, r) -> r.gender()));
        COLUMNS.put("course", new Column("Course", 12, false, (i, r) -> r.subjectCode()));
        COLUMNS.put("ojtSubjectCode", new Column("Subject code", 14, false, (i, r) -> r.ojtSubjectCode()));
        COLUMNS.put("year", new Column("Year", 10, false, (i, r) -> r.year()));
        COLUMNS.put("email", new Column("Email", 30, false, (i, r) -> r.email()));
        COLUMNS.put("contacts", new Column("Contact numbers", 26, true,
                (i, r) -> r.contacts() == null || r.contacts().isEmpty() ? r.contact() : String.join(" / ", r.contacts())));
        COLUMNS.put("birthday", new Column("Birthday", 16, false, (i, r) -> dateOrText(r.birthday())));
        COLUMNS.put("address", new Column("Address", 34, true, (i, r) -> r.address()));
        COLUMNS.put("company", new Column("Company", 32, true, (i, r) -> r.companyName()));
        COLUMNS.put("department", new Column("Department", 22, true, (i, r) -> r.departmentName()));
        COLUMNS.put("status", new Column("Status", 12, false, (i, r) -> r.status()));
        COLUMNS.put("account", new Column("Account", 24, false, (i, r) -> accountLabel(r.accountState())));
        COLUMNS.put("moa", new Column("MOA", 20, false,
                (i, r) -> r.moaState() == null ? null : moaLabel(r.moaDaysLeft(), r.moaState())));
        COLUMNS.put("setupCompletedAt", new Column("Account set up on", 18, false, (i, r) -> dayOf(r.setupCompletedAt())));
        COLUMNS.put("passwordExpiresAt", new Column("Temporary password expires", 18, false,
                (i, r) -> dayOf(r.passwordExpiresAt())));
        // Batch 22: pag-verify pagkatapos ng setup (kapareho ng lib/verification.ts)
        COLUMNS.put("verificationStatus", new Column("Verification status", 22, false,
                (i, r) -> r.verification() == null ? null : verificationLabel(r.verification().status())));
        COLUMNS.put("verifiedAt", new Column("Verified on", 18, false,
                (i, r) -> r.verification() == null ? null : dayOf(r.verification().verifiedAt())));
        COLUMNS.put("verifiedBy", new Column("Verified by", 20, false,
                (i, r) -> r.verification() == null ? null : r.verification().verifiedBy()));
        COLUMNS.put("verifyLinkSentAt", new Column("Link sent on", 18, false,
                (i, r) -> r.verification() == null ? null : dayOf(r.verification().linkSentAt())));
        COLUMNS.put("startDate", new Column("Training start", 18, false, (i, r) -> TrainingDatesService.parseStored(r.startDate())));
        COLUMNS.put("endDate", new Column("Training end", 18, false, (i, r) -> TrainingDatesService.parseStored(r.endDate())));
        COLUMNS.put("deployedAt", new Column("Deployed on", 18, false, (i, r) -> TrainingDatesService.parseStored(r.deployedAt())));
        COLUMNS.put("requiredHours", new Column("Required hours", 14, false, (i, r) -> r.requiredHours()));
        COLUMNS.put("renderedHours", new Column("Hours rendered (Checked)", 16, false, (i, r) -> r.renderedHours()));
        COLUMNS.put("hoursProgress", new Column("Hours progress %", 12, false,
                (i, r) -> r.hoursProgress() == null ? null : BigDecimal.valueOf(r.hoursProgress())));
        COLUMNS.put("requirements", new Column("Requirements checked", 14, false,
                (i, r) -> r.requirementsTotal() == null ? null : r.requirementsDone() + " / " + r.requirementsTotal()));
        COLUMNS.put("archived", new Column("Archived", 10, false, (i, r) -> r.archived() ? "Yes" : "No"));
    }

    /** Ang hindi maitatago (laging kasama) */
    public static final List<String> LOCKED = List.of("studentNumber", "lastname", "firstname");

    public static List<String> allColumns() {
        return List.copyOf(COLUMNS.keySet());
    }

    /** Mga kilalang key lang, sa ayos na hiniling; laging kasama ang Student ID at Name (sa unahan kapag wala) */
    public static List<String> columns(List<String> raw) {
        List<String> out = new ArrayList<>();
        if (raw != null) {
            for (String k : raw) {
                String key = k == null ? "" : k.trim();
                if (COLUMNS.containsKey(key) && !out.contains(key)) out.add(key);
            }
        }
        int at = out.indexOf("num") == 0 ? 1 : 0;
        for (String k : LOCKED) {
            if (!out.contains(k)) out.add(Math.min(at, out.size()), k);
            at = out.indexOf(k) + 1;
        }
        return out;
    }

    public static List<String> headers(List<String> keys) {
        return keys.stream().map(k -> COLUMNS.get(k).header()).toList();
    }

    public void writeCsv(List<StudentRow> rows, List<String> keys, OutputStream out) throws IOException {
        CsvWriter csv = new CsvWriter(out);
        csv.row(headers(keys));
        for (List<Object> v : values(rows, keys)) csv.row(v);
        csv.flush();
    }

    public void write(List<StudentRow> rows, List<String> keys, String title, OutputStream out) throws IOException {
        List<TableSheet.Col> cols = keys.stream().map(k -> {
            Column c = COLUMNS.get(k);
            return new TableSheet.Col(c.header(), c.width(), c.wrap());
        }).toList();
        int frozen = 0;
        for (String k : keys) {
            if (k.equals("num") || LOCKED.contains(k)) frozen++;
            else break;
        }
        TableSheet.write("Students", cols, values(rows, keys), frozen, title, out);
    }

    static List<List<Object>> values(List<StudentRow> rows, List<String> keys) {
        List<List<Object>> out = new ArrayList<>();
        int i = 1;
        for (StudentRow r : rows) {
            List<Object> v = new ArrayList<>();
            for (String k : keys) v.add(COLUMNS.get(k).value().apply(i, r));
            out.add(v);
            i++;
        }
        return out;
    }

    /** Kapareho ng lib/accountState.ts */
    static String accountLabel(String state) {
        if (state == null) return null;
        return switch (state) {
            case "REGISTERED" -> "Registered";
            case "NOT_REGISTERED" -> "Not registered";
            case "IMPORTED" -> "Imported, first login pending";
            case "TEMPORARY" -> "Temporary password";
            case "EXPIRED" -> "Password expired";
            case "DISABLED" -> "Disabled";
            case "VERIFY_EMAIL" -> "Waiting for email verification";
            case "AWAITING_APPROVAL" -> "Waiting for your verification";
            default -> state;
        };
    }

    /** Batch 22: kapareho ng VERIFICATION_LABEL sa lib/verification.ts */
    static String verificationLabel(String status) {
        if (status == null) return null;
        return switch (status) {
            case "WAITING_EMAIL" -> "Waiting: email";
            case "WAITING_YOU" -> "Waiting: you";
            case "VERIFIED" -> "Verified";
            default -> status;
        };
    }

    /** Kapareho ng moaLabel sa lib/moa.ts */
    static String moaLabel(Integer daysLeft, String state) {
        if (MoaStatus.NONE.equals(state) || daysLeft == null) return "No MOA date";
        if (MoaStatus.VALID.equals(state)) return "Valid";
        if (MoaStatus.EXPIRED.equals(state)) {
            int d = -daysLeft;
            return d == 1 ? "Expired 1 day ago" : "Expired " + d + " days ago";
        }
        if (daysLeft == 0) return "Expires today";
        if (daysLeft == 1) return "Expires tomorrow";
        return "Expires in " + daysLeft + " days";
    }

    /** "2099-06-02T10:00" → petsa lang */
    private static LocalDate dayOf(String raw) {
        return raw == null || raw.length() < 10 ? null : MoaStatus.parse(raw);
    }

    private static Object dateOrText(String raw) {
        if (raw == null || raw.isBlank()) return null;
        LocalDate d = MoaStatus.parse(raw);
        return d != null ? d : raw;
    }
}
