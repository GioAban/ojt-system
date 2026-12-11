package com.iodev.practicum.service;

import org.apache.poi.ss.usermodel.*;

import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Batch 35: binabasa ang file ng company import (.xlsx o .csv). Hiwalay ito sa StudentImportService (sadyang hindi
 * ginalaw ang student import): parehong paraan, sariling kopya.
 * - CSV: UTF-8 (may BOM o wala); kapag hindi UTF-8, Windows-1252 (ANSI ng Excel sa Windows) at may babala.
 *   Comma o semicolon. Quotes at "" sa loob ng quotes.
 * - .xlsx: unang sheet lang, mga value lang (hindi pinapatakbo ang formula). Ang .xls ay hindi tinatanggap.
 */
public final class CompanyImportFiles {

    private CompanyImportFiles() {}

    public static final String ANSI_WARNING = "This file wasn't saved as UTF-8. We read it as Windows (ANSI). "
            + "Check that letters like ñ look right below.";

    public record Table(List<List<String>> rows, String sheetName, boolean ansi) {}

    public static Table read(String fileName, byte[] bytes) {
        String lower = fileName == null ? "" : fileName.trim().toLowerCase(Locale.ROOT);
        if (bytes == null || bytes.length == 0) throw ActionException.bad("The file is empty.");
        if (bytes.length > CompanyImportRules.MAX_BYTES) {
            throw ActionException.bad(String.format(Locale.ROOT, "This file is %.1f MB. The limit is 2 MB. Save it as "
                    + ".xlsx or .csv with only the company columns.", bytes.length / (1024.0 * 1024.0)));
        }
        if (lower.endsWith(".xlsx")) {
            try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
                Sheet sheet = wb.getSheetAt(0);
                return new Table(readSheet(sheet), sheet.getSheetName(), false);
            } catch (ActionException e) {
                throw e;
            } catch (Exception e) {
                throw ActionException.bad("We couldn't read this Excel file. Open it, save it again as .xlsx, and try again.");
            }
        }
        if (lower.endsWith(".csv") || lower.endsWith(".txt")) {
            String text;
            boolean ansi = false;
            try {
                text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
            } catch (CharacterCodingException e) {
                text = new String(bytes, Charset.forName("windows-1252"));
                ansi = true;
            }
            if (text.startsWith("\uFEFF")) text = text.substring(1);
            return new Table(parseCsv(text), null, ansi);
        }
        if (lower.endsWith(".xls")) {
            throw ActionException.bad("Old Excel files (.xls) aren't supported. Open it in Excel and save it as .xlsx.");
        }
        throw ActionException.bad("Choose an Excel (.xlsx) or CSV (.csv) file.");
    }

    static List<List<String>> readSheet(Sheet sheet) {
        DataFormatter fmt = new DataFormatter(Locale.US);
        List<List<String>> out = new ArrayList<>();
        int count = 0;
        for (Row r : sheet) {
            // Hangganan para sa file na may libu-libong walang-lamang row na naka-format
            if (++count > CompanyImportRules.MAX_ROWS * 4 + 50) break;
            List<String> cells = new ArrayList<>();
            int last = Math.min(Math.max(r.getLastCellNum(), 0), CompanyImportRules.MAX_COLS + 1);
            for (int c = 0; c < last; c++) {
                Cell cell = r.getCell(c);
                if (cell == null) { cells.add(""); continue; }
                String v;
                if (cell.getCellType() == CellType.FORMULA) {
                    v = switch (cell.getCachedFormulaResultType()) {
                        case STRING -> cell.getStringCellValue();
                        case NUMERIC -> fmt.formatRawCellContents(cell.getNumericCellValue(), -1, "General");
                        case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
                        default -> "";
                    };
                } else if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
                    // Batch 37 (c): ang petsa sa Excel ay yyyy-mm-dd (hindi "3/4/26" na puwedeng mabasa sa dalawang paraan)
                    v = cell.getLocalDateTimeCellValue().toLocalDate().toString();
                } else {
                    v = fmt.formatCellValue(cell);
                }
                cells.add(v);
            }
            while (out.size() < r.getRowNum()) out.add(new ArrayList<>());
            out.add(cells);
        }
        return out;
    }

    static List<List<String>> parseCsv(String text) {
        char sep = ',';
        int nl = text.indexOf('\n');
        String first = nl < 0 ? text : text.substring(0, nl);
        if (first.chars().filter(ch -> ch == ';').count() > first.chars().filter(ch -> ch == ',').count()) sep = ';';
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') { cur.append('"'); i++; }
                    else quoted = false;
                } else cur.append(ch);
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == sep) {
                row.add(cur.toString());
                cur.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cur.toString());
                cur.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else cur.append(ch);
        }
        if (cur.length() > 0 || !row.isEmpty()) {
            row.add(cur.toString());
            rows.add(row);
        }
        return rows;
    }

    static boolean blankRow(List<String> cells) {
        for (String c : cells) if (!CompanyImportRules.clean(c).isEmpty()) return false;
        return true;
    }
}
