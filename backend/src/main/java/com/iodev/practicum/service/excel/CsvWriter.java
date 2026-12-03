package com.iodev.practicum.service.excel;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * Batch 13: CSV na tama sa Excel: UTF-8 na may BOM (para lumabas nang tama ang Ñ at may tuldik), CRLF, at
 * pag-quote ayon sa RFC 4180 (may , " CR o LF → nasa "..." at ang " ay nagiging ""). Isang halaga bawat column.
 * Ang petsa ay ISO (yyyy-MM-dd); ang numero ay payak. Laban sa formula injection: {@link SafeText}.
 */
public final class CsvWriter {

    private static final byte[] BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    private final Writer out;

    public CsvWriter(OutputStream stream) throws IOException {
        stream.write(BOM);
        this.out = new OutputStreamWriter(stream, StandardCharsets.UTF_8);
    }

    public void row(List<?> values) throws IOException {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) b.append(',');
            b.append(cell(values.get(i)));
        }
        b.append("\r\n");
        out.write(b.toString());
    }

    public void flush() throws IOException {
        out.flush();
    }

    /** Isang cell bilang CSV text */
    public static String cell(Object v) {
        if (v == null) return "";
        String s;
        if (v instanceof LocalDate d) s = d.toString();
        else if (v instanceof java.math.BigDecimal n) s = n.stripTrailingZeros().toPlainString();
        else if (v instanceof Number n) s = n.toString();
        else s = SafeText.forCsv(v.toString());
        if (s.indexOf(',') >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0 || s.indexOf('\r') >= 0) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
