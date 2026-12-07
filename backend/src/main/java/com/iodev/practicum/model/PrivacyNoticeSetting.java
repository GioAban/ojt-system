package com.iodev.practicum.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Batch 23: ang contact at retention ng Privacy Notice, itinatakda ng director sa Settings. Idinadagdag lang ang row
 * (hindi binabago o binubura): ang pinakabagong row ang kasalukuyang halaga, at ang table mismo ang talaan ng sino at
 * kailan nagbago. Walang row = walang contact ("contact your coordinator") at ang default na retention.
 */
@Entity
@Table(name = "privacy_notice_settings")
public class PrivacyNoticeSetting {

    public static final String SAVED = "SAVED";
    public static final String CONTACT_CLEARED = "CONTACT_CLEARED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "contact_name", length = 120)
    private String contactName;

    @Column(name = "contact_position", length = 120)
    private String contactPosition;

    @Column(name = "contact_email", length = 254)
    private String contactEmail;

    @Column(name = "contact_phone", length = 40)
    private String contactPhone;

    /** null = ang default na teksto (PrivacyNoticeService.DEFAULT_RETENTION) */
    @Column(name = "retention", length = 300)
    private String retention;

    @Column(name = "action", nullable = false, length = 20)
    private String action;

    @Column(name = "changed_by_director_id", nullable = false)
    private Long changedByDirectorId;

    @Column(name = "changed_by_name", nullable = false)
    private String changedByName;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private LocalDateTime changedAt;

    public Long getId() { return id; }
    public String getContactName() { return contactName; }
    public void setContactName(String contactName) { this.contactName = contactName; }
    public String getContactPosition() { return contactPosition; }
    public void setContactPosition(String contactPosition) { this.contactPosition = contactPosition; }
    public String getContactEmail() { return contactEmail; }
    public void setContactEmail(String contactEmail) { this.contactEmail = contactEmail; }
    public String getContactPhone() { return contactPhone; }
    public void setContactPhone(String contactPhone) { this.contactPhone = contactPhone; }
    public String getRetention() { return retention; }
    public void setRetention(String retention) { this.retention = retention; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public Long getChangedByDirectorId() { return changedByDirectorId; }
    public void setChangedByDirectorId(Long changedByDirectorId) { this.changedByDirectorId = changedByDirectorId; }
    public String getChangedByName() { return changedByName; }
    public void setChangedByName(String changedByName) { this.changedByName = changedByName; }
    public LocalDateTime getChangedAt() { return changedAt; }
    public void setChangedAt(LocalDateTime changedAt) { this.changedAt = changedAt; }
}
