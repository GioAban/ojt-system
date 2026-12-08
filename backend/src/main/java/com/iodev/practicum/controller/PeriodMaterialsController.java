package com.iodev.practicum.controller;

import com.iodev.practicum.dto.SubmissionDtos.MaterialDto;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.MonthlyDtr;
import com.iodev.practicum.model.MonthlyWeeklyReport;
import com.iodev.practicum.model.PeriodMaterial;
import com.iodev.practicum.model.Semester;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.MonthlyDtrRepository;
import com.iodev.practicum.repository.MonthlyWeeklyReportRepository;
import com.iodev.practicum.service.PeriodMaterialService;
import com.iodev.practicum.service.RequirementStorage;
import com.iodev.practicum.service.SemesterArchivedException;
import com.iodev.practicum.storage.FileStorageService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Batch 31: mga file ng coordinator sa isang weekly report period o DTR month (opsyonal). Pareho ang uri, laki at
 * bilang ng requirement attachments. Ang student ay nagda-download sa StudentWorkController.
 *   /api/coordinator/requirements/{weekly|dtr}/{id}/materials
 */
@RestController
@RequestMapping("/api/coordinator/requirements/{type:weekly|dtr}/{id:\\d+}/materials")
public class PeriodMaterialsController {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final CoordinatorRepository coordinators;
    private final MonthlyWeeklyReportRepository weeklyRepository;
    private final MonthlyDtrRepository dtrRepository;
    private final PeriodMaterialService materials;
    private final FileStorageService storage;
    private final RequirementStorage templateStorage;

    public PeriodMaterialsController(CoordinatorRepository coordinators, MonthlyWeeklyReportRepository weeklyRepository,
                                     MonthlyDtrRepository dtrRepository, PeriodMaterialService materials,
                                     FileStorageService storage, RequirementStorage templateStorage) {
        this.coordinators = coordinators;
        this.weeklyRepository = weeklyRepository;
        this.dtrRepository = dtrRepository;
        this.materials = materials;
        this.storage = storage;
        this.templateStorage = templateStorage;
    }

    /** Ang period at ang may-ari; error kung wala o hindi sa coordinator na ito */
    private record Period(MonthlyWeeklyReport weekly, MonthlyDtr dtr, Semester semester, String template,
                          ResponseEntity<?> error) {}

    private Period period(String type, Long id, Authentication auth) {
        Coordinator c = coordinators.findByUserEmail(auth.getName()).orElse(null);
        if (c == null) return new Period(null, null, null, null, ResponseEntity.status(403).body("Coordinator profile not found."));
        if (PeriodMaterialService.WEEKLY.equals(type)) {
            MonthlyWeeklyReport w = weeklyRepository.findById(id).orElse(null);
            if (w == null) return new Period(null, null, null, null, ResponseEntity.status(404).body("Not found."));
            if (!w.getCoordinator().getId().equals(c.getId())) {
                return new Period(null, null, null, null, ResponseEntity.status(403).body("You can only manage your own periods."));
            }
            return new Period(w, null, w.getSemester(), w.getTemplate(), null);
        }
        MonthlyDtr d = dtrRepository.findById(id).orElse(null);
        if (d == null) return new Period(null, null, null, null, ResponseEntity.status(404).body("Not found."));
        if (!d.getCoordinator().getId().equals(c.getId())) {
            return new Period(null, null, null, null, ResponseEntity.status(403).body("You can only manage your own periods."));
        }
        return new Period(null, d, d.getSemester(), d.getTemplate(), null);
    }

    private static void writable(Period p) {
        if (Boolean.TRUE.equals(p.semester().getIsArchived())) throw new SemesterArchivedException();
    }

    public record TemplateDto(String name, String url) {}

    public record ListResponse(List<MaterialDto> items, TemplateDto template, int maxFiles) {}

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<?> list(@PathVariable String type, @PathVariable Long id, Authentication auth) {
        Period p = period(type, id, auth);
        if (p.error() != null) return p.error();
        // Ang lumang "template" ng period (kung mayroon) ay ipinapakita kasama ng mga bagong file
        TemplateDto template = null;
        if (p.template() != null && !p.template().isBlank()) {
            String t = p.template().trim();
            String url;
            try { url = templateStorage.presignGet(t, Duration.ofMinutes(30)); }
            catch (RuntimeException e) { url = null; }
            template = new TemplateDto(t.substring(t.lastIndexOf('/') + 1), url);
        }
        return ResponseEntity.ok(new ListResponse(
                materials.list(type, id).stream().map(PeriodMaterialService::toDto).toList(),
                template, PeriodMaterialService.MAX_PER_PERIOD));
    }

    /**
     * Multipart: "files" (isa o higit) at opsyonal na "meta", isang JSON array na kapareho ang ayos ng files:
     * [{"title": "...", "category": "DTR_FORM"}]. Lahat o wala: kapag may maling file, walang nase-save.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public ResponseEntity<?> upload(@PathVariable String type, @PathVariable Long id,
                                    @RequestParam("files") List<MultipartFile> files,
                                    @RequestParam(value = "meta", required = false) String meta,
                                    Authentication auth) {
        Period p = period(type, id, auth);
        if (p.error() != null) return p.error();
        writable(p);

        if (files == null || files.isEmpty()) return ResponseEntity.badRequest().body("Please choose at least one file.");
        if (files.size() > PeriodMaterialService.MAX_FILES_PER_UPLOAD) {
            return ResponseEntity.badRequest().body("You can upload up to " + PeriodMaterialService.MAX_FILES_PER_UPLOAD
                    + " files at a time.");
        }
        if (materials.count(type, id) + files.size() > PeriodMaterialService.MAX_PER_PERIOD) {
            return ResponseEntity.badRequest().body("A period can have up to " + PeriodMaterialService.MAX_PER_PERIOD + " files.");
        }
        for (MultipartFile f : files) {
            String problem = storage.validate(f);
            if (problem != null) return ResponseEntity.badRequest().body(problem);
        }

        List<String> titles = new ArrayList<>();
        List<String> categories = new ArrayList<>();
        try {
            JsonNode arr = meta == null || meta.isBlank() ? null : JSON.readTree(meta);
            for (int i = 0; i < files.size(); i++) {
                JsonNode n = arr != null && arr.isArray() && i < arr.size() ? arr.get(i) : null;
                String title = n != null && n.hasNonNull("title") ? n.get("title").asString() : null;
                String category = n != null && n.hasNonNull("category") ? n.get("category").asString()
                        : PeriodMaterialService.defaultCategory(type);
                String problem = PeriodMaterialService.checkTitle(title);
                if (problem == null) problem = PeriodMaterialService.checkCategory(category);
                if (problem != null) {
                    return ResponseEntity.badRequest().body("\"" + FileStorageService.cleanName(files.get(i).getOriginalFilename())
                            + "\": " + problem);
                }
                titles.add(title);
                categories.add(category);
            }
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body("The file details couldn't be read. Please try again.");
        }

        List<FileStorageService.StoredFile> stored = new ArrayList<>();
        String folder = "periods/" + type + "/" + id;
        try {
            for (MultipartFile f : files) stored.add(storage.store(f, folder));
        } catch (IOException e) {
            stored.forEach(s -> storage.delete(s.storedName()));
            return ResponseEntity.status(500).body("Couldn't save the files. Please try again.");
        }
        try {
            List<MaterialDto> out = new ArrayList<>();
            for (int i = 0; i < stored.size(); i++) {
                out.add(PeriodMaterialService.toDto(materials.save(p.weekly(), p.dtr(), stored.get(i),
                        titles.get(i), categories.get(i))));
            }
            return ResponseEntity.ok(out);
        } catch (RuntimeException e) {
            stored.forEach(s -> storage.delete(s.storedName()));
            throw e;
        }
    }

    public record EditRequest(String title, String category) {}

    @PatchMapping("/{materialId}")
    @Transactional
    public ResponseEntity<?> edit(@PathVariable String type, @PathVariable Long id, @PathVariable Long materialId,
                                  @RequestBody EditRequest request, Authentication auth) {
        Period p = period(type, id, auth);
        if (p.error() != null) return p.error();
        writable(p);
        PeriodMaterial m = materials.find(type, id, materialId);
        if (m == null) return ResponseEntity.status(404).body("File not found.");
        if (request == null) return ResponseEntity.badRequest().body("Request body is required.");
        String problem = PeriodMaterialService.checkTitle(request.title());
        if (problem == null && request.category() != null) problem = PeriodMaterialService.checkCategory(request.category());
        if (problem != null) return ResponseEntity.badRequest().body(problem);
        m.setTitle(PeriodMaterialService.cleanTitle(request.title()));
        if (request.category() != null) m.setCategory(request.category());
        return ResponseEntity.ok(PeriodMaterialService.toDto(m));
    }

    @DeleteMapping("/{materialId}")
    @Transactional
    public ResponseEntity<?> delete(@PathVariable String type, @PathVariable Long id, @PathVariable Long materialId,
                                    Authentication auth) {
        Period p = period(type, id, auth);
        if (p.error() != null) return p.error();
        writable(p);
        PeriodMaterial m = materials.find(type, id, materialId);
        if (m == null) return ResponseEntity.status(404).body("File not found.");
        boolean fileGone = materials.delete(m, p.semester().getId());
        return ResponseEntity.ok(Map.of("fileDeleted", fileGone));
    }

    @GetMapping("/{materialId}/file")
    @Transactional(readOnly = true)
    public ResponseEntity<?> file(@PathVariable String type, @PathVariable Long id, @PathVariable Long materialId,
                                  Authentication auth) {
        Period p = period(type, id, auth);
        if (p.error() != null) return p.error();
        PeriodMaterial m = materials.find(type, id, materialId);
        if (m == null) return ResponseEntity.status(404).body("File not found.");
        return materials.fileResponse(m);
    }
}
