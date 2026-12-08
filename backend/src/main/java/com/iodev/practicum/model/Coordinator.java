package com.iodev.practicum.model;

import jakarta.persistence.*;
import java.sql.Timestamp;

@Entity
@Table(name = "coordinators")
public class Coordinator {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @ManyToOne
    @JoinColumn(name = "program_id", nullable = false)
    private Program program;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CoordinatorType type = CoordinatorType.STAFF;

    @Column(name = "employee_number", nullable = false, length = 50, unique = true)
    private String employeeNumber;

    @Column(name = "professional_titles", length = 255)
    private String professionalTitles;

    /** Batch 27: mga contact number ng coordinator (hanggang 5, isa bawat linya; ang una ang pangunahin). Sa Profile lang */
    @Column(name = "contact_numbers", length = 1300)
    private String contactNumbers;

    /** Batch 27: maikling posisyon / opisina (hal. "OJT Coordinator, CITE Office"). Sa Profile lang */
    @Column(name = "position", length = 100)
    private String position;

    /** Kapag false, hindi na makakapag-request ang students ng bagong company/department */
    @Column(name = "accepting_company_requests", nullable = false,
            columnDefinition = "TINYINT(1) NOT NULL DEFAULT 1")
    private Boolean acceptingCompanyRequests = true;

    /** Settings ng coordinator para sa students niya (Batch 6). false = nakatago; ang datos ay hindi binubura. */
    @Column(name = "student_weekly_editor", nullable = false, columnDefinition = "TINYINT(1) NOT NULL DEFAULT 1")
    private Boolean studentWeeklyEditor = true;

    @Column(name = "student_dtr_maker", nullable = false, columnDefinition = "TINYINT(1) NOT NULL DEFAULT 1")
    private Boolean studentDtrMaker = true;

    @Column(name = "student_eval_encoding", nullable = false, columnDefinition = "TINYINT(1) NOT NULL DEFAULT 1")
    private Boolean studentEvalEncoding = true;

    /** Batch 30: true = "Don't allow students to unsubmit". 0 / null = puwede (gaya ng dati) */
    @Column(name = "student_unsubmit_locked", nullable = false, columnDefinition = "TINYINT(1) NOT NULL DEFAULT 0")
    private Boolean studentUnsubmitLocked = false;

    /** Batch 14: ilang araw bago matapos ang MOA kapag dilaw na ang row (7-180; Company & department list) */
    @Column(name = "moa_warning_days", nullable = false, columnDefinition = "INT NOT NULL DEFAULT 60")
    private Integer moaWarningDays = 60;

    /** Paano vine-verify ang registration ng students niya: EMAIL (link sa email) o MANUAL (siya mismo) */
    public static final String VERIFY_EMAIL = "EMAIL";
    public static final String VERIFY_MANUAL = "MANUAL";

    @Column(name = "registration_verification", nullable = false, length = 10,
            columnDefinition = "VARCHAR(10) NOT NULL DEFAULT 'EMAIL'")
    private String registrationVerification = VERIFY_EMAIL;

    /** Kailan huling pinalitan ang paraan; ang 7-araw na paglilinis ay nagbibilang mula rito kapag mas bago */
    @Column(name = "registration_verification_changed_at")
    private java.time.LocalDateTime registrationVerificationChangedAt;

    @org.hibernate.annotations.CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    @org.hibernate.annotations.UpdateTimestamp
    @Column(name = "updated_at")
    private Timestamp updatedAt;

    public Coordinator() {}

    public Boolean getAcceptingCompanyRequests() { return acceptingCompanyRequests == null || acceptingCompanyRequests; }
    public void setAcceptingCompanyRequests(Boolean v) { this.acceptingCompanyRequests = v; }

    /** null = naka-on (gaya ng dati) */
    public boolean isStudentWeeklyEditor() { return studentWeeklyEditor == null || studentWeeklyEditor; }
    public void setStudentWeeklyEditor(Boolean v) { this.studentWeeklyEditor = v; }
    public boolean isStudentDtrMaker() { return studentDtrMaker == null || studentDtrMaker; }
    public void setStudentDtrMaker(Boolean v) { this.studentDtrMaker = v; }
    public boolean isStudentEvalEncoding() { return studentEvalEncoding == null || studentEvalEncoding; }
    public void setStudentEvalEncoding(Boolean v) { this.studentEvalEncoding = v; }
    public boolean isStudentUnsubmitLocked() { return Boolean.TRUE.equals(studentUnsubmitLocked); }
    public void setStudentUnsubmitLocked(Boolean v) { this.studentUnsubmitLocked = v; }

    /** Ang naka-save, o 60 kapag wala o labas sa saklaw */
    public int getMoaWarningDays() { return com.iodev.practicum.service.MoaStatus.warningDays(moaWarningDays); }
    public void setMoaWarningDays(Integer v) { this.moaWarningDays = v; }

    /** null o hindi kilala = EMAIL (gaya ng dati) */
    public String getRegistrationVerification() {
        return VERIFY_MANUAL.equalsIgnoreCase(registrationVerification) ? VERIFY_MANUAL : VERIFY_EMAIL;
    }
    public void setRegistrationVerification(String v) { this.registrationVerification = v; }
    public boolean isManualVerification() { return VERIFY_MANUAL.equals(getRegistrationVerification()); }
    public java.time.LocalDateTime getRegistrationVerificationChangedAt() { return registrationVerificationChangedAt; }
    public void setRegistrationVerificationChangedAt(java.time.LocalDateTime v) { this.registrationVerificationChangedAt = v; }

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }

    public Program getProgram() { return program; }
    public void setProgram(Program program) { this.program = program; }

    public CoordinatorType getType() { return type; }

    /** Batch 24: ang lumang ADMIN ay ang pahintulot na baguhin ang shared skills list lang (walang ibang epekto) */
    public boolean canEditSkills() { return type == CoordinatorType.ADMIN; }
    public void setType(CoordinatorType type) { this.type = type; }

    public String getEmployeeNumber() { return employeeNumber; }
    public void setEmployeeNumber(String employeeNumber) { this.employeeNumber = employeeNumber; }

    public String getProfessionalTitles() { return professionalTitles; }
    public void setProfessionalTitles(String professionalTitles) { this.professionalTitles = professionalTitles; }

    public String getContactNumbers() { return contactNumbers; }
    public void setContactNumbers(String contactNumbers) { this.contactNumbers = contactNumbers; }

    public String getPosition() { return position; }
    public void setPosition(String position) { this.position = position; }

    public Timestamp getCreatedAt() { return createdAt; }
    public void setCreatedAt(Timestamp createdAt) { this.createdAt = createdAt; }

    public Timestamp getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Timestamp updatedAt) { this.updatedAt = updatedAt; }
}