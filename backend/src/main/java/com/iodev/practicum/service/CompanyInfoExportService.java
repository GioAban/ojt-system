package com.iodev.practicum.service;

import com.iodev.practicum.service.CompanyInfoListService.Row;
import com.iodev.practicum.service.excel.XlsxSheets.Styles;
import org.apache.commons.io.output.CloseShieldOutputStream;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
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
        COLUMNS.put("company", new Column("COMPANY NAME", 40, true, (i, r) -> companyName(r)));
        COLUMNS.put("address", new Column("COMPANY ADDRESS", 40, true, (i, r) -> r.address()));
        COLUMNS.put("contact", new Column("Contact No.", 20, true, (i, r) -> r.contactNumber()));
        COLUMNS.put("supervisor", new Column("Supervisor's Name", 26, true, (i, r) -> r.supervisorName()));
        COLUMNS.put("position", new Column("Position", 24, true, (i, r) -> r.supervisorPosition()));
        COLUMNS.put("started", new Column("Date Started", 18, false, (i, r) -> date(r.startDate())));
        COLUMNS.put("location", new Column("Location", 16, true, (i, r) -> r.location()));
        COLUMNS.put("ended", new Column("Date Ended", 18, false, (i, r) -> date(r.endDate())));
        COLUMNS.put("department", new Column("Department", 22, true, (i, r) -> r.departmentName()));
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
    public static final List<String> DEFAULT_COLUMNS = List.of("num", "studentId", "name", "code", "company", "address",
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
        try (SXSSFWorkbook wb = new SXSSFWorkbook(100)) {
            wb.setCompressTempFiles(true);
            Styles st = new Styles(wb);
            CellStyle wrap = wb.createCellStyle();
            wrap.setWrapText(true);
            wrap.setVerticalAlignment(VerticalAlignment.TOP);
            CellStyle top = wb.createCellStyle();
            top.setVerticalAlignment(VerticalAlignment.TOP);
            CellStyle date = wb.createCellStyle();
            date.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("mmmm d, yyyy"));
            date.setVerticalAlignment(VerticalAlignment.TOP);
            date.setAlignment(org.apache.poi.ss.usermodel.HorizontalAlignment.LEFT);
            // Batch 13: ang text na mukhang formula (= + - @, hindi numero ng telepono) ay laging text
            CellStyle wrapQuoted = wb.createCellStyle();
            wrapQuoted.cloneStyleFrom(wrap);
            wrapQuoted.setQuotePrefixed(true);
            CellStyle topQuoted = wb.createCellStyle();
            topQuoted.cloneStyleFrom(top);
            topQuoted.setQuotePrefixed(true);
            CellStyle hours = wb.createCellStyle();
            hours.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("0.##"));
            hours.setVerticalAlignment(VerticalAlignment.TOP);
            hours.setAlignment(org.apache.poi.ss.usermodel.HorizontalAlignment.LEFT);
            CellStyle header = wb.createCellStyle();
            header.cloneStyleFrom(st.header);
            header.setWrapText(true);
            header.setVerticalAlignment(VerticalAlignment.BOTTOM);

            SXSSFSheet sh = wb.createSheet("Company information");
            List<Column> cols = keys.stream().map(COLUMNS::get).toList();

            org.apache.poi.ss.usermodel.Row h = sh.createRow(0);
            for (int c = 0; c < cols.size(); c++) {
                Cell cell = h.createCell(c);
                cell.setCellValue(cols.get(c).header());
                cell.setCellStyle(header);
                sh.setColumnWidth(c, cols.get(c).width() * 256);
            }

            int r = 1;
            for (Row row : rows) {
                org.apache.poi.ss.usermodel.Row x = sh.createRow(r);
                for (int c = 0; c < cols.size(); c++) {
                    Column col = cols.get(c);
                    Object v = col.value().apply(r, row);
                    if (v == null) continue;
                    Cell cell = x.createCell(c);
                    if (v instanceof Integer n) {
                        cell.setCellValue(n);
                        cell.setCellStyle(top);
                    } else if (v instanceof java.math.BigDecimal n) {
                        cell.setCellValue(n.doubleValue());
                        cell.setCellStyle(hours);
                    } else if (v instanceof LocalDate d) {
                        cell.setCellValue(d);
                        cell.setCellStyle(date);
                    } else {
                        String text = v.toString();
                        cell.setCellValue(text);
                        boolean quoted = com.iodev.practicum.service.excel.SafeText.risky(text);
                        cell.setCellStyle(col.wrap() ? (quoted ? wrapQuoted : wrap) : (quoted ? topQuoted : top));
                    }
                }
                r++;
            }

            if (!cols.isEmpty()) {
                sh.setAutoFilter(new CellRangeAddress(0, Math.max(0, r - 1), 0, cols.size() - 1));
                // Naka-freeze ang header at ang #, Student ID at Name (kapag nakikita)
                int frozen = 0;
                for (String k : keys) {
                    if (k.equals("num") || k.equals("studentId") || k.equals("name")) frozen++;
                    else break;
                }
                sh.createFreezePane(frozen, 1);
            }
            r++;
            Cell note = sh.createRow(r).createCell(0);
            note.setCellValue(AnalyticsExportService.PRIVACY_NOTE);
            Cell t = sh.createRow(r + 1).createCell(0);
            t.setCellValue(title);

            wb.write(CloseShieldOutputStream.wrap(out));
        }
    }

    /** "GONZALES, PRINCESS BERNADETTE B." gaya ng listahan */
    static String name(Row r) {
        String mi = r.middleInitial() == null || r.middleInitial().isBlank() ? ""
                : " " + r.middleInitial().trim().replaceAll("\\.?$", ".");
        return (nz(r.lastname()) + ", " + nz(r.firstname()) + mi).toUpperCase(Locale.ROOT);
    }

    /** "Company - Department"; walang department kapag N/A */
    static String companyName(Row r) {
        String d = nz(r.departmentName());
        return d.isEmpty() || d.equalsIgnoreCase("N/A") ? nz(r.companyName()) : nz(r.companyName()) + " - " + d;
    }

    private static LocalDate date(String raw) {
        return TrainingDatesService.parseStored(raw);
    }

    private static String nz(String v) {
        return v == null ? "" : v.trim();
    }
}
