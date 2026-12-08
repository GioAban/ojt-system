package com.iodev.practicum.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Batch 27: kasaysayan ng account ng coordinator (users) at ng director: pangalan, contact, posisyon, password at ang
 * mga binago ng director sa coordinator. HINDI kailanman nagtatabi ng password o token. Walang foreign key.
 */
@Entity
@Table(name = "staff_account_events", indexes = @Index(name = "idx_staff_account_events_account", columnList = "account_type,account_id"))
public class StaffAccountEvent {

    public static final String USER = "USER";
    public static final String DIRECTOR = "DIRECTOR";

    public static final String NAME_CHANGED = "NAME_CHANGED";
    public static final String CONTACT_CHANGED = "CONTACT_CHANGED";
    public static final String POSITION_CHANGED = "POSITION_CHANGED";
    public static final String PASSWORD_CHANGED = "PASSWORD_CHANGED";
    public static final String PASSWORD_RESET_BY_DIRECTOR = "PASSWORD_RESET_BY_DIRECTOR";
    public static final String EMAIL_CHANGED_BY_DIRECTOR = "EMAIL_CHANGED_BY_DIRECTOR";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** USER (coordinator) o DIRECTOR: kaninong account */
    @Column(name = "account_type", nullable = false, length = 20)
    private String accountType;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    /** Sino ang gumawa: USER o DIRECTOR */
    @Column(name = "actor_type", nullable = false, length = 20)
    private String actorType;

    @Column(name = "actor_id")
    private Long actorId;

    @Column(nullable = false, length = 40)
    private String type;

    /** Luma → bago para sa pangalan, posisyon at email lang; "changed" para sa contact; walang laman para sa password */
    @Column(length = 600)
    private String detail;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public String getAccountType() { return accountType; }
    public void setAccountType(String accountType) { this.accountType = accountType; }
    public Long getAccountId() { return accountId; }
    public void setAccountId(Long accountId) { this.accountId = accountId; }
    public String getActorType() { return actorType; }
    public void setActorType(String actorType) { this.actorType = actorType; }
    public Long getActorId() { return actorId; }
    public void setActorId(Long actorId) { this.actorId = actorId; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getDetail() { return detail; }
    public void setDetail(String detail) { this.detail = detail; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
