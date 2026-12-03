package com.iodev.practicum.service.excel;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Mga pantulong sa Excel (Apache POI SXSSF) na iisa para sa Analytics, Backup at Company information:
 * mga style, totoong uri ng cell (numero/petsa/text) at sheet na may naka-freeze na header at AutoFilter.
 */
public final class XlsxSheets {

    private XlsxSheets() {}

    public static void cell(Row row, int i, String text, CellStyle style) {
        Cell c = row.createCell(i);
        c.setCellValue(text);
        if (style != null) c.setCellStyle(style);
    }

    /** Totoong uri ng cell: numero, petsa (may format), o text */
    public static int put(Row row, int i, Object v, Styles st) {
        if (v == null) return 0;
        Cell c = row.createCell(i);
        if (v instanceof Number n) {
            c.setCellValue(n.doubleValue());
            return String.valueOf(n).length();
        }
        if (v instanceof java.sql.Timestamp ts) v = ts.toLocalDateTime();
        if (v instanceof java.sql.Date d) v = d.toLocalDate();
        if (v instanceof LocalDateTime dt) {
            if (dt.toLocalTime().equals(java.time.LocalTime.MIDNIGHT)) {
                c.setCellValue(dt.toLocalDate());
                c.setCellStyle(st.date);
                return 10;
            }
            c.setCellValue(dt);
            c.setCellStyle(st.dateTime);
            return 16;
        }
        if (v instanceof LocalDate d) {
            c.setCellValue(d);
            c.setCellStyle(st.date);
            return 10;
        }
        String s = v.toString();
        if (s.length() > 32000) s = s.substring(0, 32000);
        c.setCellValue(s);
        // Batch 13: ang text na mukhang formula (= + - @) ay text pa rin kahit i-edit sa Excel
        if (SafeText.risky(s)) c.setCellStyle(st.quoted);
        return s.length();
    }

    public static final class Styles {
        public final CellStyle header, bold, date, dateTime, wrap;
        /** Batch 13: text na may "quote prefix" (hindi mababasang formula); para sa SafeText.risky */
        public final CellStyle quoted;

        public Styles(Workbook wb) {
            Font b = wb.createFont();
            b.setBold(true);
            header = wb.createCellStyle();
            header.setFont(b);
            header.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            header.setBorderBottom(BorderStyle.THIN);
            bold = wb.createCellStyle();
            bold.setFont(b);
            CreationHelper h = wb.getCreationHelper();
            date = wb.createCellStyle();
            date.setDataFormat(h.createDataFormat().getFormat("yyyy-mm-dd"));
            dateTime = wb.createCellStyle();
            dateTime.setDataFormat(h.createDataFormat().getFormat("yyyy-mm-dd hh:mm"));
            wrap = wb.createCellStyle();
            wrap.setWrapText(false);
            quoted = wb.createCellStyle();
            quoted.setQuotePrefixed(true);
        }
    }

    /** Isang sheet: header na bold at naka-freeze, AutoFilter, at lapad ng column ayon sa header at laman */
    public static final class Table {
        private final SXSSFSheet sheet;
        private final Styles st;
        private final int[] widths;
        private int row = 1;

        public Table(SXSSFWorkbook wb, Styles st, String name, String... headers) {
            this.sheet = wb.createSheet(name);
            this.st = st;
            this.widths = new int[headers.length];
            Row h = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                cell(h, i, headers[i], st.header);
                widths[i] = headers[i].length() + 2;
            }
            sheet.createFreezePane(0, 1);
        }

        public void add(Object... values) {
            Row r = sheet.createRow(row++);
            for (int i = 0; i < values.length && i < widths.length; i++) {
                int len = put(r, i, values[i], st);
                if (row <= 200) widths[i] = Math.max(widths[i], len + 2);
            }
        }

        /** Ibinabalik ang bilang ng rows (walang header) */
        public int finish() {
            for (int i = 0; i < widths.length; i++) sheet.setColumnWidth(i, Math.min(60, Math.max(10, widths[i])) * 256);
            sheet.setAutoFilter(new CellRangeAddress(0, Math.max(0, row - 1), 0, widths.length - 1));
            return row - 1;
        }
    }
}
