package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.AnalyticsExportService;
import com.iodev.practicum.service.AnalyticsService;
import com.iodev.practicum.service.AnalyticsService.Scope;
import com.iodev.practicum.service.RateLimiter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pag-download ng Excel ng Analytics (raw rows ng saklaw at filter) at ng "Backup my data" (ZIP, All time).
 * Coordinator lang (/api/coordinator/**), sariling students lang. Isa-isang download bawat coordinator, at may
 * hangganan (6 bawat 10 minuto) para hindi mapagod ang maliit na server. Walang datos na naitatala sa log.
 */
@RestController
public class AnalyticsExportController {

    private static final Logger log = LoggerFactory.getLogger(AnalyticsExportController.class);
    private static final long TEN_MINUTES = 10 * 60_000;
    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    /** Mga coordinator na may download na tumatakbo pa */
    private final Set<Long> running = ConcurrentHashMap.newKeySet();

    @Autowired private CoordinatorRepository coordinatorRepository;
    @Autowired private AnalyticsService analytics;
    @Autowired private AnalyticsExportService export;
    @Autowired private RateLimiter limiter;

    @GetMapping("/api/coordinator/analytics/export.xlsx")
    public ResponseEntity<StreamingResponseBody> excel(@RequestParam(required = false) String scope,
                                   @RequestParam(required = false) String schoolYear,
                                   @RequestParam(required = false) Long semesterId,
                                   @RequestParam(required = false) String section,
                                   @RequestParam(required = false) Long companyId,
                                   @RequestParam(required = false) String subjectCode, Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return text(403, "Coordinator profile not found.");
        Scope found;
        try {
            found = analytics.scope(c.getId(), scope, schoolYear, semesterId, section, companyId);
        } catch (ActionException e) {
            return text(e.getStatus(), e.getMessage());
        }
        // Batch 16: Subject code filter
        Scope sc = found == null ? null : found.withSubjectCode(subjectCode);
        String name = "analytics-" + slug(sc) + "-" + LocalDate.now() + ".xlsx";
        return start(c, name, XLSX, out -> export.writeWorkbook(sc, by(c), out));
    }

    /** "Backup my data": All time, ZIP na may workbook, files.csv (metadata lang) at README.txt */
    @GetMapping("/api/coordinator/backup.zip")
    public ResponseEntity<StreamingResponseBody> backup(Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return text(403, "Coordinator profile not found.");
        Scope sc = analytics.scope(c.getId(), AnalyticsService.ALL, null, null, null, null);
        String name = "ojt-backup-" + LocalDate.now() + ".zip";
        return start(c, name, MediaType.parseMediaType("application/zip"), out -> export.writeBackup(sc, by(c), out));
    }

    private interface Writer {
        void write(java.io.OutputStream out) throws java.io.IOException;
    }

    private ResponseEntity<StreamingResponseBody> start(Coordinator c, String filename, MediaType type, Writer writer) {
        if (!limiter.allow("export:" + c.getId(), 6, TEN_MINUTES)) {
            return text(429, "Please wait a moment before downloading again.");
        }
        if (!running.add(c.getId())) {
            return text(429, "Your previous download is still being prepared. Please wait for it to finish.");
        }
        StreamingResponseBody body = out -> {
            try {
                writer.write(out);
            } catch (RuntimeException | java.io.IOException e) {
                log.warn("Export failed for coordinator {}", c.getId(), e);
                throw e;
            } finally {
                running.remove(c.getId());
            }
        };
        return ResponseEntity.ok()
                .contentType(type)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .body(body);
    }

    /** Maikling mensahe (text) bilang sagot kapag hindi maibibigay ang file */
    private static ResponseEntity<StreamingResponseBody> text(int status, String message) {
        byte[] bytes = message.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return ResponseEntity.status(status).contentType(MediaType.TEXT_PLAIN).body(out -> out.write(bytes));
    }

    private static String slug(Scope sc) {
        String v = sc.label() == null ? sc.kind() : sc.label();
        v = v.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-+|-+$)", "");
        return v.isEmpty() ? "analytics" : v.length() > 40 ? v.substring(0, 40) : v;
    }

    private static String by(Coordinator c) {
        return c.getUser() == null || c.getUser().getFullname() == null ? "Coordinator" : c.getUser().getFullname();
    }

    private Coordinator current(Authentication auth) {
        return auth == null ? null : coordinatorRepository.findByUserEmail(auth.getName()).orElse(null);
    }
}
