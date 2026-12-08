package com.iodev.practicum.model;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;

import java.sql.Timestamp;

/**
 * Batch 31: naka-save na file na hindi nabura nang alisin ang row nito (hal. naka-lock ang file sa disk). Sinusubukan
 * ulit ng PendingFileCleanup bawat oras; binubura ang row kapag wala na ang file. Ginagamit lang ng period files
 * (hindi binago ang ugali ng requirement attachments). Talaan lang ito ng paglilinis kaya walang ArchivedSemesterGuard:
 * dapat malinis ang file kahit naka-archive na ang semester.
 */
@Entity
@Table(name = "pending_file_deletions")
public class PendingFileDeletion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "stored_path", nullable = false, length = 1024)
    private String storedPath;

    /** Saan galing (hal. "period_materials") */
    @Column(nullable = false, length = 40)
    private String source;

    /** Para sa Reset ng semester; null = hindi alam */
    @Column(name = "semester_id")
    private Long semesterId;

    @Column(length = 500)
    private String error;

    @Column(nullable = false)
    private int attempts;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    @Column(name = "last_attempt_at")
    private Timestamp lastAttemptAt;

    public Long getId() { return id; }
    public String getStoredPath() { return storedPath; }
    public void setStoredPath(String storedPath) { this.storedPath = storedPath; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public Long getSemesterId() { return semesterId; }
    public void setSemesterId(Long semesterId) { this.semesterId = semesterId; }
    public String getError() { return error; }
    public void setError(String error) { this.error = error; }
    public int getAttempts() { return attempts; }
    public void setAttempts(int attempts) { this.attempts = attempts; }
    public Timestamp getCreatedAt() { return createdAt; }
    public Timestamp getLastAttemptAt() { return lastAttemptAt; }
    public void setLastAttemptAt(Timestamp lastAttemptAt) { this.lastAttemptAt = lastAttemptAt; }
}
