package com.iodev.practicum.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Batch 24: talaan ng bawat "Reset data" ng isang semester (nananatili pagkatapos ng reset; walang foreign key sa
 * semester, kinokopya ang pangalan). Ito rin ang lock: ang RUNNING na row na mas bata sa ilang minuto ay humaharang
 * sa pangalawang reset at sa mga write sa semester na iyon. Ang mas matanda (hal. naputol ng restart) ay hindi.
 */
@Entity
@Table(name = "semester_resets", indexes = @Index(name = "idx_semester_resets_semester", columnList = "semester_id"))
public class SemesterReset {

    public static final String RUNNING = "RUNNING";
    public static final String DONE = "DONE";
    public static final String FILES_PENDING = "FILES_PENDING";
    /** Pumalya ang pagbura sa database (walang nabura: iisang transaction) */
    public static final String FAILED = "FAILED";
    /** Naiwang RUNNING (hal. restart habang nagre-reset): walang nabura dahil naka-rollback ang transaction */
    public static final String INTERRUPTED = "INTERRUPTED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "semester_id", nullable = false)
    private Long semesterId;

    @Column(name = "semester_name", length = 255)
    private String semesterName;

    @Column(name = "director_id")
    private Long directorId;

    @Column(name = "director_name", length = 255)
    private String directorName;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "status", length = 20, nullable = false)
    private String status;

    /** Bilang bawat table (JSON) */
    @Column(name = "counts", columnDefinition = "TEXT")
    private String counts;

    @Column(name = "files_total")
    private Integer filesTotal;

    @Column(name = "files_deleted")
    private Integer filesDeleted;

    @Column(name = "files_failed")
    private Integer filesFailed;

    /** Mga file na hindi pa nabubura (isang path bawat linya) */
    @Column(name = "pending_files", columnDefinition = "LONGTEXT")
    private String pendingFiles;

    public Long getId() { return id; }
    public Long getSemesterId() { return semesterId; }
    public void setSemesterId(Long semesterId) { this.semesterId = semesterId; }
    public String getSemesterName() { return semesterName; }
    public void setSemesterName(String semesterName) { this.semesterName = semesterName; }
    public Long getDirectorId() { return directorId; }
    public void setDirectorId(Long directorId) { this.directorId = directorId; }
    public String getDirectorName() { return directorName; }
    public void setDirectorName(String directorName) { this.directorName = directorName; }
    public LocalDateTime getStartedAt() { return startedAt; }
    public void setStartedAt(LocalDateTime startedAt) { this.startedAt = startedAt; }
    public LocalDateTime getFinishedAt() { return finishedAt; }
    public void setFinishedAt(LocalDateTime finishedAt) { this.finishedAt = finishedAt; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getCounts() { return counts; }
    public void setCounts(String counts) { this.counts = counts; }
    public Integer getFilesTotal() { return filesTotal; }
    public void setFilesTotal(Integer filesTotal) { this.filesTotal = filesTotal; }
    public Integer getFilesDeleted() { return filesDeleted; }
    public void setFilesDeleted(Integer filesDeleted) { this.filesDeleted = filesDeleted; }
    public Integer getFilesFailed() { return filesFailed; }
    public void setFilesFailed(Integer filesFailed) { this.filesFailed = filesFailed; }
    public String getPendingFiles() { return pendingFiles; }
    public void setPendingFiles(String pendingFiles) { this.pendingFiles = pendingFiles; }
}
