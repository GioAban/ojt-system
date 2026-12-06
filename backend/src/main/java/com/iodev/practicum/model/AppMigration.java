package com.iodev.practicum.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Batch 16: tanda na tapos na ang isang beses na pag-aayos ng datos sa pag-start (hal. ang backfill ng napatunayang
 * email), para hindi na ito ulitin sa susunod na start. Idinadagdag lang.
 */
@Entity
@Table(name = "app_migrations")
public class AppMigration {

    @Id
    @Column(length = 80)
    private String name;

    @Column(name = "applied_at", nullable = false)
    private LocalDateTime appliedAt;

    @Column(length = 300)
    private String detail;

    public AppMigration() {}

    public AppMigration(String name, String detail) {
        this.name = name;
        this.detail = detail;
        this.appliedAt = LocalDateTime.now();
    }

    public String getName() { return name; }
    public LocalDateTime getAppliedAt() { return appliedAt; }
    public String getDetail() { return detail; }
}
