package com.iodev.practicum.service.excel;

import com.iodev.practicum.service.AnalyticsExportService;
import com.iodev.practicum.service.excel.XlsxSheets.Styles;
import org.apache.commons.io.output.CloseShieldOutputStream;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Batch 18: isang sheet na table (header, mga row, filter, naka-freeze ang unang mga column, privacy note at pamagat).
 * Iisang anyo para sa Company information at sa Students list. Ang text na mukhang formula ay laging text (SafeText).
 * Halaga: Integer, BigDecimal (oras), LocalDate (petsa) o text; null = walang laman.
 */
public final class TableSheet {

    public record Col(String header, int width, boolean wrap) {}

    private TableSheet() {}

    public static void write(String sheetName, List<Col> cols, List<List<Object>> rows, int frozenColumns, String title,
                             OutputStream out) throws IOException {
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
            date.setAlignment(HorizontalAlignment.LEFT);
            CellStyle wrapQuoted = wb.createCellStyle();
            wrapQuoted.cloneStyleFrom(wrap);
            wrapQuoted.setQuotePrefixed(true);
            CellStyle topQuoted = wb.createCellStyle();
            topQuoted.cloneStyleFrom(top);
            topQuoted.setQuotePrefixed(true);
            CellStyle hours = wb.createCellStyle();
            hours.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("0.##"));
            hours.setVerticalAlignment(VerticalAlignment.TOP);
            hours.setAlignment(HorizontalAlignment.LEFT);
            CellStyle header = wb.createCellStyle();
            header.cloneStyleFrom(st.header);
            header.setWrapText(true);
            header.setVerticalAlignment(VerticalAlignment.BOTTOM);

            SXSSFSheet sh = wb.createSheet(sheetName);
            org.apache.poi.ss.usermodel.Row h = sh.createRow(0);
            for (int c = 0; c < cols.size(); c++) {
                Cell cell = h.createCell(c);
                cell.setCellValue(cols.get(c).header());
                cell.setCellStyle(header);
                sh.setColumnWidth(c, cols.get(c).width() * 256);
            }

            int r = 1;
            for (List<Object> values : rows) {
                org.apache.poi.ss.usermodel.Row x = sh.createRow(r);
                for (int c = 0; c < cols.size() && c < values.size(); c++) {
                    Object v = values.get(c);
                    if (v == null) continue;
                    Cell cell = x.createCell(c);
                    if (v instanceof Integer n) {
                        cell.setCellValue(n);
                        cell.setCellStyle(top);
                    } else if (v instanceof BigDecimal n) {
                        cell.setCellValue(n.doubleValue());
                        cell.setCellStyle(hours);
                    } else if (v instanceof Double n) {
                        cell.setCellValue(n);
                        cell.setCellStyle(hours);
                    } else if (v instanceof LocalDate d) {
                        cell.setCellValue(d);
                        cell.setCellStyle(date);
                    } else {
                        String text = v.toString();
                        cell.setCellValue(text);
                        boolean quoted = SafeText.risky(text);
                        cell.setCellStyle(cols.get(c).wrap() ? (quoted ? wrapQuoted : wrap) : (quoted ? topQuoted : top));
                    }
                }
                r++;
            }

            if (!cols.isEmpty()) {
                sh.setAutoFilter(new CellRangeAddress(0, Math.max(0, r - 1), 0, cols.size() - 1));
                sh.createFreezePane(Math.max(0, frozenColumns), 1);
            }
            r++;
            Cell note = sh.createRow(r).createCell(0);
            note.setCellValue(AnalyticsExportService.PRIVACY_NOTE);
            Cell t = sh.createRow(r + 1).createCell(0);
            t.setCellValue(title);

            wb.write(CloseShieldOutputStream.wrap(out));
        }
    }
}
