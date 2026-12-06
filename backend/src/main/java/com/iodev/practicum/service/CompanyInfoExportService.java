package com.iodev.practicum.service;

import com.iodev.practicum.service.CompanyInfoListService.Row;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * Excel ng Company information, sa ayos ng listahan ng HTE na ginagamit ng mga coordinator:
 * #, Student ID, NAME, CODE, COMPANY NAME, COMPANY ADDRESS, Contact No., Supervisor's Name, Position, Date Started,
 * Location (at ang mga dagdag na column kapag nakikita sa screen). Ang mga column ay ang nakikita, sa parehong ayos.
 */
@Service
public class CompanyInfoExportService {

    /** key → [header, lapad (characters)] at kung paano kunin ang halaga */
    private record Column(String header, int width, boolean wrap, BiFunction<Integer, Row, Object> value) {}

    private static final Map<String, Column> COLUMNS = new LinkedHashMap<>();

    static {
        COLUMNS.put("num", new Column("#", 5, false, (i, r) -> i));
        COLUMNS.put("studentId", new Column("Student ID", 14, false, (i, r) -> r.studentNumber()));
        COLUMNS.put("name", new Column("NAME", 30, true, (i, r) -> name(r)));
        COLUMNS.put("code", new Column("CODE", 10, false, (i, r) -> r.subjectCode()));
        // Batch 16: Subject code, kasunod ng Course code
        COLUMNS.put("ojtSubjectCode", new Column("Subject code", 14, false, (i, r) -> r.ojtSubjectCode()));
        // Batch 18: Company lang; ang Department ay sariling column kasunod nito (dati "Company - Department")
        COLUMNS.put("company", new Column("COMPANY NAME", 40, true, (i, r) -> companyName(r)));
        COLUMNS.put("department", new Column("Department", 22, true, (i, r) -> r.departmentName()));
        COLUMNS.put("address", new Column("COMPANY ADDRESS", 40, true, (i, r) -> r.address()));
        COLUMNS.put("contact", new Column("Contact No.", 20, true, (i, r) -> r.contactNumber()));
        COLUMNS.put("supervisor", new Column("Supervisor's Name", 26, true, (i, r) -> r.supervisorName()));
        COLUMNS.put("position", new Column("Position", 24, true, (i, r) -> r.supervisorPosition()));
        COLUMNS.put("started", new Column("Date Started", 18, false, (i, r) -> date(r.startDate())));
        COLUMNS.put("location", new Column("Location", 16, true, (i, r) -> r.location()));
        COLUMNS.put("ended", new Column("Date Ended", 18, false, (i, r) -> date(r.endDate())));
        COLUMNS.put("status", new Column("Status", 12, false, (i, r) -> r.status()));
        COLUMNS.put("year", new Column("Year level", 12, false, (i, r) -> r.year()));
        COLUMNS.put("deployedOn", new Column("Deployed on", 18, false, (i, r) -> date(r.deployedAt())));
        // Batch 13: required hours (program o custom), Checked na oras at % (hanggang 100, gaya ng Dashboard)
        COLUMNS.put("requiredHours", new Column("Required hours", 14, false, (i, r) -> r.requiredHours()));
        COLUMNS.put("requiredSource", new Column("Required hours from", 16, false,
                (i, r) -> r.requiredSource() == null ? null : r.requiredSource().equals("custom") ? "Custom" : "Program"));
        COLUMNS.put("hours", new Column("Hours rendered (Checked)", 16, false, (i, r) -> r.renderedHours()));
        COLUMNS.put("progress", new Column("Progress %", 12, false,
                (i, r) -> r.progress() == null ? null : java.math.BigDecimal.valueOf(r.progress())));
    }

    /** Lahat ng column (para sa "CSV (all columns)"), sa ayos ng mapa */
    public static List<String> allColumns() {
        return List.copyOf(COLUMNS.keySet());
    }

    /**
     * Batch 13: CSV ng parehong mga column at ayos (UTF-8 na may BOM, RFC 4180, ISO na petsa, laban sa formula
     * injection). Isang halaga bawat column.
     */
    public void writeCsv(List<Row> rows, List<String> keys, OutputStream out) throws IOException {
        com.iodev.practicum.service.excel.CsvWriter csv = new com.iodev.practicum.service.excel.CsvWriter(out);
        csv.row(headers(keys));
        int i = 1;
        for (Row row : rows) {
            List<Object> values = new ArrayList<>();
            for (String k : keys) values.add(COLUMNS.get(k).value().apply(i, row));
            csv.row(values);
            i++;
        }
        csv.flush();
    }

    /** Ang default (ang mga column sa larawan ng listahan) */
    public static final List<String> DEFAULT_COLUMNS = List.of("num", "studentId", "name", "code", "company", "department", "address",
            "contact", "supervisor", "position", "started", "location");

    /** Mga kilalang key lang, sa ayos na hiniling; walang laman o lahat mali = default */
    public static List<String> columns(String raw) {
        List<String> out = new ArrayList<>();
        if (raw != null) {
            for (String k : raw.split(",")) {
                String key = k.trim();
                if (COLUMNS.containsKey(key) && !out.contains(key)) out.add(key);
            }
        }
        return out.isEmpty() ? DEFAULT_COLUMNS : out;
    }

    public static List<String> headers(List<String> keys) {
        return keys.stream().map(k -> COLUMNS.get(k).header()).toList();
    }

    public void write(List<Row> rows, List<String> keys, String title, OutputStream out) throws IOException {
        List<Column> cols = keys.stream().map(COLUMNS::get).toList();
        List<List<Object>> values = new ArrayList<>();
        int i = 1;
        for (Row row : rows) {
            List<Object> v = new ArrayList<>();
            for (Column c : cols) v.add(c.value().apply(i, row));
            values.add(v);
            i++;
        }
        // Naka-freeze ang header at ang #, Student ID at Name (kapag nakikita)
        int frozen = 0;
        for (String k : keys) {
            if (k.equals("num") || k.equals("studentId") || k.equals("name")) frozen++;
            else break;
        }
        com.iodev.practicum.service.excel.TableSheet.write("Company information",
                cols.stream().map(c -> new com.iodev.practicum.service.excel.TableSheet.Col(c.header(), c.width(), c.wrap())).toList(),
                values, frozen, title, out);
    }

    /** "GONZALES, PRINCESS BERNADETTE B." gaya ng listahan */
    static String name(Row r) {
        String mi = r.middleInitial() == null || r.middleInitial().isBlank() ? ""
                : " " + r.middleInitial().trim().replaceAll("\\.?$", ".");
        return (nz(r.lastname()) + ", " + nz(r.firstname()) + mi).toUpperCase(Locale.ROOT);
    }

    /** Batch 18: ang pangalan ng company lang (ang Department ay sariling column) */
    static String companyName(Row r) {
        return nz(r.companyName());
    }

    private static LocalDate date(String raw) {
        return TrainingDatesService.parseStored(raw);
    }

    private static String nz(String v) {
        return v == null ? "" : v.trim();
    }
}
