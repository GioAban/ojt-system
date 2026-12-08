package com.iodev.practicum.service;

import com.iodev.practicum.dto.SubmissionDtos.MaterialDto;
import com.iodev.practicum.model.MonthlyDtr;
import com.iodev.practicum.model.MonthlyWeeklyReport;
import com.iodev.practicum.model.PendingFileDeletion;
import com.iodev.practicum.model.PeriodMaterial;
import com.iodev.practicum.repository.PendingFileDeletionRepository;
import com.iodev.practicum.repository.PeriodMaterialRepository;
import com.iodev.practicum.storage.FileStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Batch 31: ang mga file ng coordinator sa isang weekly report period o DTR month. Pareho ang imbakan, uri at laki
 * ng mga requirement attachment (FileStorageService); ang ginagamit ng coordinator (PeriodMaterialsController) at ng
 * student (StudentWorkController).
 */
@Service
public class PeriodMaterialService {

    private static final Logger log = LoggerFactory.getLogger(PeriodMaterialService.class);

    /** Kapareho ng requirement attachments (RequirementFilesController) */
    public static final int MAX_FILES_PER_UPLOAD = 10;
    public static final int MAX_PER_PERIOD = 20;
    public static final int TITLE_MAX = 120;

    public static final String WEEKLY = "weekly";
    public static final String DTR = "dtr";

    private final PeriodMaterialRepository repository;
    private final PendingFileDeletionRepository pending;
    private final FileStorageService storage;

    public PeriodMaterialService(PeriodMaterialRepository repository, PendingFileDeletionRepository pending,
                                 FileStorageService storage) {
        this.repository = repository;
        this.pending = pending;
        this.storage = storage;
    }

    public List<PeriodMaterial> list(String type, Long periodId) {
        return WEEKLY.equals(type) ? repository.findByMonthlyWeeklyReportIdOrderByIdAsc(periodId)
                : repository.findByMonthlyDtrIdOrderByIdAsc(periodId);
    }

    public PeriodMaterial find(String type, Long periodId, Long id) {
        return (WEEKLY.equals(type) ? repository.findByIdAndMonthlyWeeklyReportId(id, periodId)
                : repository.findByIdAndMonthlyDtrId(id, periodId)).orElse(null);
    }

    public long count(String type, Long periodId) {
        return WEEKLY.equals(type) ? repository.countByMonthlyWeeklyReportId(periodId)
                : repository.countByMonthlyDtrId(periodId);
    }

    /** Ang default na uri ayon sa period */
    public static String defaultCategory(String type) {
        return WEEKLY.equals(type) ? PeriodMaterial.WEEKLY_REPORT_FORM : PeriodMaterial.DTR_FORM;
    }

    /** null = maayos; kung hindi, ang mensahe */
    public static String checkTitle(String title) {
        if (title == null) return null;
        String t = title.trim();
        if (t.length() > TITLE_MAX) return "The title is too long (max " + TITLE_MAX + " characters).";
        if (t.contains("<") || t.contains(">")) return "Don't use < or > in the title.";
        return null;
    }

    public static String checkCategory(String category) {
        return category == null || PeriodMaterial.CATEGORIES.contains(category) ? null : "Choose the kind of file.";
    }

    public static String cleanTitle(String title) {
        if (title == null) return null;
        String t = title.trim().replaceAll("\\s+", " ");
        return t.isEmpty() ? null : t;
    }

    /** Bagong row (naka-save na ang file); isa lang sa dalawang period ang may laman */
    public PeriodMaterial save(MonthlyWeeklyReport weekly, MonthlyDtr dtr, FileStorageService.StoredFile s,
                               String title, String category) {
        PeriodMaterial m = new PeriodMaterial();
        m.setMonthlyWeeklyReport(weekly);
        m.setMonthlyDtr(dtr);
        m.setTitle(cleanTitle(title));
        m.setCategory(category);
        m.setName(s.originalName());
        m.setStoredName(s.storedName());
        m.setContentType(s.contentType());
        m.setSizeBytes(s.size());
        return repository.save(m);
    }

    /**
     * Binubura ang row at ang naka-save na file. Kapag ayaw mabura ng file (hal. naka-lock), naiiwan ito sa
     * pending_file_deletions at susubukan ulit bawat oras (PendingFileCleanup).
     * @return true kung nabura na rin ang file
     */
    public boolean delete(PeriodMaterial m, Long semesterId) {
        String path = m.getStoredName();
        repository.delete(m);
        try {
            storage.deleteStrict(path);
            return true;
        } catch (IOException | RuntimeException e) {
            PendingFileDeletion p = new PendingFileDeletion();
            p.setStoredPath(path);
            p.setSource("period_materials");
            p.setSemesterId(semesterId);
            p.setError(shortError(e));
            pending.save(p);
            log.warn("Period file {} could not be deleted yet; it will be retried: {}", path, shortError(e));
            return false;
        }
    }

    static String shortError(Exception e) {
        String m = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
        return m.length() > 500 ? m.substring(0, 500) : m;
    }

    public static MaterialDto toDto(PeriodMaterial m) {
        return new MaterialDto(m.getId(), "FILE", m.getName(), null, m.getSizeBytes(), m.getContentType(),
                m.getTitle(), m.getCategory());
    }

    /** Ang file mismo (bukas sa page; ang browser ang magda-download) */
    public ResponseEntity<?> fileResponse(PeriodMaterial m) {
        Path path = storage.resolve(m.getStoredName());
        if (path == null || !Files.isRegularFile(path)) {
            return ResponseEntity.status(404).body("File not found on the server.");
        }
        MediaType type;
        try {
            type = MediaType.parseMediaType(m.getContentType() == null
                    ? storage.contentTypeFor(m.getName()) : m.getContentType());
        } catch (RuntimeException e) {
            type = MediaType.APPLICATION_OCTET_STREAM;
        }
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(m.getName(), StandardCharsets.UTF_8).build().toString())
                .body(new FileSystemResource(path));
    }
}
