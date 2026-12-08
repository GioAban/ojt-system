package com.iodev.practicum.model;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.sql.Timestamp;

/**
 * Batch 31: file ng coordinator sa isang weekly report period o DTR month (hal. Weekly report form, DTR form).
 * Isa lang sa dalawang link ang may laman. Nakikita at nada-download ng mga student na nakakakita ng period.
 * Read-only kapag naka-archive ang semester (ArchivedSemesterGuard, sa pamamagitan ng period).
 */
@jakarta.persistence.EntityListeners(com.iodev.practicum.service.ArchivedSemesterGuard.class)
@Entity
@Table(name = "period_materials")
public class PeriodMaterial {

    public static final String WEEKLY_REPORT_FORM = "WEEKLY_REPORT_FORM";
    public static final String DTR_FORM = "DTR_FORM";
    public static final String MIDTERM_EVALUATION_FORM = "MIDTERM_EVALUATION_FORM";
    public static final String FINAL_EVALUATION_FORM = "FINAL_EVALUATION_FORM";
    public static final String OTHER = "OTHER";
    public static final java.util.List<String> CATEGORIES = java.util.List.of(
            WEEKLY_REPORT_FORM, DTR_FORM, MIDTERM_EVALUATION_FORM, FINAL_EVALUATION_FORM, OTHER);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "monthly_weekly_report_id")
    private MonthlyWeeklyReport monthlyWeeklyReport;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "monthly_dtr_id")
    private MonthlyDtr monthlyDtr;

    @Column(length = 120)
    private String title;

    @Column(nullable = false, length = 30)
    private String category;

    @Column(nullable = false)
    private String name;

    @Column(name = "stored_name", nullable = false)
    private String storedName;

    @Column(name = "content_type", length = 120)
    private String contentType;

    @Column(name = "size_bytes")
    private Long sizeBytes;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Timestamp updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public MonthlyWeeklyReport getMonthlyWeeklyReport() { return monthlyWeeklyReport; }
    public void setMonthlyWeeklyReport(MonthlyWeeklyReport monthlyWeeklyReport) { this.monthlyWeeklyReport = monthlyWeeklyReport; }
    public MonthlyDtr getMonthlyDtr() { return monthlyDtr; }
    public void setMonthlyDtr(MonthlyDtr monthlyDtr) { this.monthlyDtr = monthlyDtr; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getStoredName() { return storedName; }
    public void setStoredName(String storedName) { this.storedName = storedName; }
    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }
    public Long getSizeBytes() { return sizeBytes; }
    public void setSizeBytes(Long sizeBytes) { this.sizeBytes = sizeBytes; }
    public Timestamp getCreatedAt() { return createdAt; }
    public Timestamp getUpdatedAt() { return updatedAt; }
}
