package com.iodev.practicum.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;

@Entity
@EntityListeners({com.iodev.practicum.service.StatusChangeListener.class, com.iodev.practicum.service.ArchivedSemesterGuard.class})
@Table(name = "students", indexes = {
        // Isang Google account, isang student (maraming NULL ang puwede sa MySQL)
        @Index(name = "uk_students_google_sub", columnList = "google_sub", unique = true)
})
public class Student {

    /** Status at department nang i-load; para malaman kung binago ng coordinator (hindi column) */
    @Transient
    private String loadedStatus;

    @Transient
    private Long loadedDepartmentId;

    public String loadedStatus() { return loadedStatus; }
    public void rememberLoadedStatus(String loadedStatus) { this.loadedStatus = loadedStatus; }
    public Long loadedDepartmentId() { return loadedDepartmentId; }
    public void rememberLoadedDepartmentId(Long loadedDepartmentId) { this.loadedDepartmentId = loadedDepartmentId; }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "coordinator_id", nullable = false)
    private Coordinator coordinator;

    @ManyToOne
    @JoinColumn(name = "department_id")
    private Department department;

    @ManyToOne
    @JoinColumn(name = "semester_id", nullable = false)
    private Semester semester;

    /**
     * Course code ng student (hal. BSIT). Luma na ang pangalan ng column: ang subject_code ay ang Course code,
     * at ang Subject code ng OJT class ay nasa ojt_subject_code.
     */
    @Column(name = "subject_code", nullable = false)
    private String subjectCode;

    @Column(name = "student_number", nullable = false)
    private String studentNumber;

    @Column(nullable = false)
    private String firstname;

    @Column(nullable = false)
    private String lastname;

    @Column(name = "middle_initial")
    private String middleInitial;

    private String image;

    /** Batch 38: opsyonal na profile photo (key sa RequirementStorage, student-photos/…); null = walang photo */
    @Column(name = "photo_key", length = 255)
    private String photoKey;

    /** Batch 38: kailan huling pinalitan ang photo (ito rin ang "version" para sa cache) */
    @Column(name = "photo_updated_at")
    private java.time.LocalDateTime photoUpdatedAt;

    @Column(nullable = false)
    private String gender;

    private String birthday;

    private String contact;

    private String year;

    @Column(nullable = false)
    private String status = "For Approval";

    @Column(name = "moa_status", length = 30)
    private String moaStatus;

    @Column(name = "deployed_date")
    private String deployedDate;

    /** Petsa at oras ng pag-deploy (Manila time). Bago ito, deployed_date lang (petsa) ang mayroon */
    @Column(name = "deployed_at")
    private java.time.LocalDateTime deployedAt;

    @Column(name = "start_training_date")
    private String startTrainingDate;

    /** Period of training "to": itinatakda ng coordinator (hiwalay sa completed_date) */
    @Column(name = "end_training_date")
    private LocalDate endTrainingDate;

    @Column(name = "completed_date")
    private String completedDate;

    @Column(name = "hired_date")
    private LocalDate hiredDate;

    @Column(name = "job_related_to_course")
    private String jobRelatedToCourse;

    @Column(name = "employability_level")
    private String employabilityLevel;

    @Column(name = "predicted_employability_level")
    private String predictedEmployabilityLevel;

    @Column(name = "prediction_confidence", precision = 5, scale = 2)
    private BigDecimal predictionConfidence;

    @Column(name = "predicted_at")
    private Timestamp predictedAt;

    @Column(name = "rendered_hours", precision = 10, scale = 2, nullable = false)
    private BigDecimal renderedHours = BigDecimal.ZERO;

    @Column(name = "training_duration", precision = 10, scale = 2)
    private BigDecimal trainingDuration;

    /**
     * Batch 13: saan galing ang training_duration. "program" = sinusunod ang required hours ng program (nagbabago
     * kapag binago ng director ang program); "custom" = itinakda ng coordinator para sa student na ito.
     * Null = luma pa (inaayos ng RequiredHoursBackfill sa pag-start).
     */
    @Column(name = "training_duration_source", length = 10)
    private String trainingDurationSource;

    private String address;

    /** Batch 29: ang bahagi-bahaging address (null / walang laman = lumang teksto lang) */
    @jakarta.persistence.Embedded
    private AddressParts addressParts;

    private String parent;

    private String guardian;

    @Column(unique = true)
    private String email;

    @Column(columnDefinition = "LONGTEXT", nullable = false)
    private String password;

    @Column(name = "temporary_password")
    private String temporaryPassword;

    @Column(name = "open_midterm_evaluation", nullable = false)
    private Boolean openMidtermEvaluation = false;

    @Column(name = "open_final_evaluation", nullable = false)
    private Boolean openFinalEvaluation = false;

    @Column(columnDefinition = "JSON")
    private String skills;

    @Column(name = "is_archived", nullable = false)
    private Boolean isArchived = false;

    @Column(name = "is_verified", nullable = false)
    private Boolean isVerified = false;

    @Column(name = "device_token")
    private String deviceToken;

    @Column(name = "must_change_password", nullable = false)
    private Boolean mustChangePassword = false;

    /** Kailan at aling bersyon ng Privacy Notice ang kinilala ng student (RA 10173) */
    @Column(name = "privacy_ack_at")
    private java.time.LocalDateTime privacyAckAt;

    @Column(name = "privacy_ack_version", length = 20)
    private String privacyAckVersion;

    /**
     * Kailangang kumpletuhin ng student ang profile sa unang login (mga nag-register sa link lang).
     * null o false = hindi tatanungin (lahat ng dati nang student).
     */
    @Column(name = "profile_required")
    private Boolean profileRequired;

    /** Kailan kinumpleto ng student ang profile; isang beses lang itinatanong */
    @Column(name = "profile_completed_at")
    private java.time.LocalDateTime profileCompletedAt;

    private String otp;

    /** Kailan inalis ng coordinator ang access (naka-archive din ang student); null = hindi */
    @Column(name = "access_revoked_at")
    private java.time.LocalDateTime accessRevokedAt;

    @Column(name = "access_revoke_reason", length = 300)
    private String accessRevokeReason;

    /** Kailan na-reset ang password; ang JWT na mas luma rito ay hindi na tinatanggap. null = walang epekto */
    @Column(name = "password_changed_at")
    private java.time.LocalDateTime passwordChangedAt;

    /** Ang "sub" ng Google account na naka-link (Batch 10); null = walang Google sign-in */
    @Column(name = "google_sub", length = 255)
    private String googleSub;

    @Column(name = "google_linked_at")
    private java.time.LocalDateTime googleLinkedAt;

    /** false = nag-register gamit ang Google at wala pang sariling password (random ang naka-save, walang tutugma) */
    @Column(name = "password_login", nullable = false, columnDefinition = "TINYINT(1) NOT NULL DEFAULT 1")
    private Boolean passwordLogin = true;

    // ---- Batch 14: account state at pinagmulan ng datos ----
    /** Wala pang account (datos lang, idinagdag o ni-reset ng coordinator); hindi makaka-login sa anumang paraan */
    public static final String NOT_REGISTERED = "NOT_REGISTERED";
    /** May account at gumagamit ng system */
    public static final String REGISTERED = "REGISTERED";
    public static final String SOURCE_COORDINATOR = "COORDINATOR";
    public static final String SOURCE_REGISTRATION = "REGISTRATION";

    /** null = hindi pa na-backfill; pareho ang tuntunin (may email = REGISTERED), tingnan ang isRegistered() */
    @Column(name = "account_state", length = 20)
    private String accountState;

    /** Kailan nagkaroon ng account (pag-link o paggawa); null sa mga dati na */
    @Column(name = "registered_at")
    private java.time.LocalDateTime registeredAt;

    /** COORDINATOR (Add student) o REGISTRATION; null sa mga dati na (hindi hinuhulaan) */
    @Column(name = "record_source", length = 20)
    private String recordSource;

    /** users.id ng coordinator na nag-encode */
    @Column(name = "record_encoded_by")
    private Long recordEncodedBy;

    @Column(name = "record_encoded_at")
    private java.time.LocalDateTime recordEncodedAt;

    /** Kailan kinumpirma ng coordinator na galing sa opisyal na talaan ng paaralan ang datos */
    @Column(name = "record_attested_at")
    private java.time.LocalDateTime recordAttestedAt;

    // ---- Batch 16: import, pansamantalang password, setup, disable, subject code, mga contact number ----

    /** Na-import ng coordinator (may default password) at hindi pa nakakapag-setup; setup lang ang mabubuksan */
    public static final String IMPORTED = "IMPORTED";
    public static final String SOURCE_IMPORT = "IMPORT";

    /** Subject code ng OJT class (hal. C223-C224); hiwalay sa Course code (subject_code). Blangko sa mga dati nang student. */
    @Column(name = "ojt_subject_code", length = 50)
    private String ojtSubjectCode;

    /**
     * Iba pang contact number bukod sa contact (ang pangunahin), isa bawat linya, ayon sa pagkakasunod.
     * Hanggang 4 dito (5 lahat). Tingnan ang ContactNumbers.
     */
    @Column(name = "other_contacts", length = 1100)
    private String otherContacts;

    /** Hanggang kailan gagana ang pansamantalang (default) password; null = walang hangganan (luma) */
    @Column(name = "default_password_expires_at")
    private java.time.LocalDateTime defaultPasswordExpiresAt;

    /** Kailan tinapos ng student ang unang setup (sariling password, email, privacy) */
    @Column(name = "setup_completed_at")
    private java.time.LocalDateTime setupCompletedAt;

    /** Aling import ang gumawa ng row na ito (UUID ng client); null = hindi galing sa import */
    @Column(name = "record_import_id", length = 36)
    private String recordImportId;

    /** Hindi makaka-login habang naka-disable; nananatili ang lahat ng datos at nakikita pa sa listahan */
    @Column(name = "disabled_at")
    private java.time.LocalDateTime disabledAt;

    @Column(name = "disabled_by")
    private Long disabledBy;

    @Column(name = "disabled_reason", length = 300)
    private String disabledReason;

    /**
     * Kailan napatunayang sa student ang email (link na binuksan niya, o Google). null = hindi pa (hal. itinype ng
     * coordinator o sa setup). Kailangan ito ng Forgot password at ng pag-link ng Google ayon sa email.
     */
    @Column(name = "email_verified_at")
    private java.time.LocalDateTime emailVerifiedAt;

    // ---- Batch 22: pag-verify ng account pagkatapos ng unang setup (import lang) ----

    /** Tapos na ang setup; hinihintay na buksan ng student ang link sa email niya */
    public static final String VERIFY_EMAIL = "VERIFY_EMAIL";
    /** Tapos na ang setup; hinihintay na i-verify ng coordinator */
    public static final String AWAITING_APPROVAL = "AWAITING_APPROVAL";
    public static final String METHOD_EMAIL = "EMAIL";
    public static final String METHOD_MANUAL = "MANUAL";
    public static final String LINK_NOT_SENT = "NOT_SENT";
    public static final String LINK_NOT_ME = "NOT_ME";

    /** 1 = galing sa import kaya kailangang ma-verify pagkatapos ng setup; 0/null = hindi (Add with login, Give login, Reset) */
    @Column(name = "verify_after_setup")
    private Boolean verifyAfterSetup;

    @Column(name = "verified_at")
    private java.time.LocalDateTime verifiedAt;

    /** users.id ng coordinator na nag-verify; null kapag sa email link */
    @Column(name = "verified_by")
    private Long verifiedBy;

    /** EMAIL o MANUAL */
    @Column(name = "verification_method", length = 10)
    private String verificationMethod;

    @Column(name = "verify_link_sent_at")
    private java.time.LocalDateTime verifyLinkSentAt;

    /** NOT_SENT (hindi naipadala) o NOT_ME ("This isn't me" sa link); null = walang problema */
    @Column(name = "verify_link_problem", length = 10)
    private String verifyLinkProblem;

    @Column(name = "verify_link_problem_at")
    private java.time.LocalDateTime verifyLinkProblemAt;

    /** Tumataas sa verify, reset, disable, archive at pagpalit ng email ng coordinator: patay ang lumang waiting token */
    @Column(name = "verify_epoch", nullable = false, columnDefinition = "INT NOT NULL DEFAULT 0")
    private Integer verifyEpoch = 0;

    @org.hibernate.annotations.CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    @org.hibernate.annotations.UpdateTimestamp
    @Column(name = "updated_at")
    private Timestamp updatedAt;

    public Student() {}

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Coordinator getCoordinator() { return coordinator; }
    public void setCoordinator(Coordinator coordinator) { this.coordinator = coordinator; }

    public Department getDepartment() { return department; }
    public void setDepartment(Department department) { this.department = department; }

    public Semester getSemester() { return semester; }
    public void setSemester(Semester semester) { this.semester = semester; }

    public String getSubjectCode() { return subjectCode; }
    public void setSubjectCode(String subjectCode) { this.subjectCode = subjectCode; }

    public String getStudentNumber() { return studentNumber; }
    public void setStudentNumber(String studentNumber) { this.studentNumber = studentNumber; }

    public String getFirstname() { return firstname; }
    public void setFirstname(String firstname) { this.firstname = firstname; }

    public String getLastname() { return lastname; }
    public void setLastname(String lastname) { this.lastname = lastname; }

    public String getMiddleInitial() { return middleInitial; }
    public void setMiddleInitial(String middleInitial) { this.middleInitial = middleInitial; }

    public String getPhotoKey() { return photoKey; }
    public void setPhotoKey(String photoKey) { this.photoKey = photoKey; }
    public java.time.LocalDateTime getPhotoUpdatedAt() { return photoUpdatedAt; }
    public void setPhotoUpdatedAt(java.time.LocalDateTime photoUpdatedAt) { this.photoUpdatedAt = photoUpdatedAt; }
    public String getImage() { return image; }
    public void setImage(String image) { this.image = image; }

    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }

    public String getBirthday() { return birthday; }
    public void setBirthday(String birthday) { this.birthday = birthday; }

    public String getContact() { return contact; }
    public void setContact(String contact) { this.contact = contact; }

    public String getYear() { return year; }
    public void setYear(String year) { this.year = year; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getMoaStatus() { return moaStatus; }
    public void setMoaStatus(String moaStatus) { this.moaStatus = moaStatus; }

    public String getDeployedDate() { return deployedDate; }
    public void setDeployedDate(String deployedDate) { this.deployedDate = deployedDate; }

    public java.time.LocalDateTime getDeployedAt() { return deployedAt; }
    public void setDeployedAt(java.time.LocalDateTime deployedAt) { this.deployedAt = deployedAt; }

    public LocalDate getEndTrainingDate() { return endTrainingDate; }
    public void setEndTrainingDate(LocalDate endTrainingDate) { this.endTrainingDate = endTrainingDate; }

    public String getStartTrainingDate() { return startTrainingDate; }
    public void setStartTrainingDate(String startTrainingDate) { this.startTrainingDate = startTrainingDate; }

    public String getCompletedDate() { return completedDate; }
    public void setCompletedDate(String completedDate) { this.completedDate = completedDate; }

    public LocalDate getHiredDate() { return hiredDate; }
    public void setHiredDate(LocalDate hiredDate) { this.hiredDate = hiredDate; }

    public String getJobRelatedToCourse() { return jobRelatedToCourse; }
    public void setJobRelatedToCourse(String jobRelatedToCourse) { this.jobRelatedToCourse = jobRelatedToCourse; }

    public String getEmployabilityLevel() { return employabilityLevel; }
    public void setEmployabilityLevel(String employabilityLevel) { this.employabilityLevel = employabilityLevel; }

    public String getPredictedEmployabilityLevel() { return predictedEmployabilityLevel; }
    public void setPredictedEmployabilityLevel(String predictedEmployabilityLevel) { this.predictedEmployabilityLevel = predictedEmployabilityLevel; }

    public BigDecimal getPredictionConfidence() { return predictionConfidence; }
    public void setPredictionConfidence(BigDecimal predictionConfidence) { this.predictionConfidence = predictionConfidence; }

    public Timestamp getPredictedAt() { return predictedAt; }
    public void setPredictedAt(Timestamp predictedAt) { this.predictedAt = predictedAt; }

    public BigDecimal getRenderedHours() { return renderedHours; }
    public void setRenderedHours(BigDecimal renderedHours) { this.renderedHours = renderedHours; }

    public BigDecimal getTrainingDuration() { return trainingDuration; }
    public void setTrainingDuration(BigDecimal trainingDuration) { this.trainingDuration = trainingDuration; }

    public String getTrainingDurationSource() { return trainingDurationSource; }
    public void setTrainingDurationSource(String trainingDurationSource) { this.trainingDurationSource = trainingDurationSource; }

    public AddressParts getAddressParts() { return addressParts; }
    public void setAddressParts(AddressParts addressParts) { this.addressParts = addressParts; }

    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }

    public String getParent() { return parent; }
    public void setParent(String parent) { this.parent = parent; }

    public String getGuardian() { return guardian; }
    public void setGuardian(String guardian) { this.guardian = guardian; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }

    public String getTemporaryPassword() { return temporaryPassword; }
    public void setTemporaryPassword(String temporaryPassword) { this.temporaryPassword = temporaryPassword; }

    public Boolean getOpenMidtermEvaluation() { return openMidtermEvaluation; }
    public void setOpenMidtermEvaluation(Boolean openMidtermEvaluation) { this.openMidtermEvaluation = openMidtermEvaluation; }

    public Boolean getOpenFinalEvaluation() { return openFinalEvaluation; }
    public void setOpenFinalEvaluation(Boolean openFinalEvaluation) { this.openFinalEvaluation = openFinalEvaluation; }

    public String getSkills() { return skills; }
    public void setSkills(String skills) { this.skills = skills; }

    public Boolean getIsArchived() { return isArchived; }
    public void setIsArchived(Boolean isArchived) { this.isArchived = isArchived; }

    public Boolean getIsVerified() { return isVerified; }
    public void setIsVerified(Boolean isVerified) { this.isVerified = isVerified; }

    public String getDeviceToken() { return deviceToken; }
    public void setDeviceToken(String deviceToken) { this.deviceToken = deviceToken; }

    public Boolean getMustChangePassword() { return mustChangePassword; }
    public void setMustChangePassword(Boolean mustChangePassword) { this.mustChangePassword = mustChangePassword; }

    public java.time.LocalDateTime getPrivacyAckAt() { return privacyAckAt; }
    public void setPrivacyAckAt(java.time.LocalDateTime privacyAckAt) { this.privacyAckAt = privacyAckAt; }

    public String getPrivacyAckVersion() { return privacyAckVersion; }
    public void setPrivacyAckVersion(String privacyAckVersion) { this.privacyAckVersion = privacyAckVersion; }

    public Boolean getProfileRequired() { return profileRequired; }
    public void setProfileRequired(Boolean profileRequired) { this.profileRequired = profileRequired; }

    public java.time.LocalDateTime getProfileCompletedAt() { return profileCompletedAt; }
    public void setProfileCompletedAt(java.time.LocalDateTime profileCompletedAt) { this.profileCompletedAt = profileCompletedAt; }

    /** Kailangan pang kumpletuhin ang profile bago magamit ang app */
    public boolean needsProfile() {
        return Boolean.TRUE.equals(profileRequired) && profileCompletedAt == null;
    }

    public String getOtp() { return otp; }
    public void setOtp(String otp) { this.otp = otp; }

    public java.time.LocalDateTime getAccessRevokedAt() { return accessRevokedAt; }
    public void setAccessRevokedAt(java.time.LocalDateTime accessRevokedAt) { this.accessRevokedAt = accessRevokedAt; }
    public String getAccessRevokeReason() { return accessRevokeReason; }
    public void setAccessRevokeReason(String accessRevokeReason) { this.accessRevokeReason = accessRevokeReason; }
    public java.time.LocalDateTime getPasswordChangedAt() { return passwordChangedAt; }
    public void setPasswordChangedAt(java.time.LocalDateTime passwordChangedAt) { this.passwordChangedAt = passwordChangedAt; }

    public String getGoogleSub() { return googleSub; }
    public void setGoogleSub(String googleSub) { this.googleSub = googleSub; }
    public java.time.LocalDateTime getGoogleLinkedAt() { return googleLinkedAt; }
    public void setGoogleLinkedAt(java.time.LocalDateTime googleLinkedAt) { this.googleLinkedAt = googleLinkedAt; }
    public String getAccountState() { return accountState; }
    public void setAccountState(String accountState) { this.accountState = accountState; }

    /**
     * Ang epektibong state: ang naka-save kapag kilala (NOT_REGISTERED, REGISTERED, IMPORTED), o (kung wala pa) ang
     * dating tuntunin na may email = may account. Batch 16: ang IMPORTED ay HINDI kailanman Registered kahit may email.
     */
    public String effectiveAccountState() {
        if (REGISTERED.equals(accountState) || NOT_REGISTERED.equals(accountState) || IMPORTED.equals(accountState)
                || VERIFY_EMAIL.equals(accountState) || AWAITING_APPROVAL.equals(accountState)) {
            return accountState;
        }
        if (accountState != null && !accountState.isBlank()) return NOT_REGISTERED; // hindi kilala: walang login
        return email != null && !email.isBlank() ? REGISTERED : NOT_REGISTERED;
    }

    /** Pansamantalang password pa ang gamit (na-import, o ni-reset/ginawa ng coordinator): setup lang ang bukas */
    public boolean hasTemporaryPassword() {
        String state = effectiveAccountState();
        return IMPORTED.equals(state) || (REGISTERED.equals(state) && Boolean.TRUE.equals(mustChangePassword));
    }

    /** Lampas na sa petsa ang pansamantalang password (null na petsa = walang hangganan) */
    public boolean temporaryPasswordExpired(java.time.LocalDateTime now) {
        return defaultPasswordExpiresAt != null && now.isAfter(defaultPasswordExpiresAt);
    }

    public boolean isDisabled() { return disabledAt != null; }

    /** Batch 16: mga kalagayang ipinapakita (badge) bukod sa REGISTERED, NOT_REGISTERED at IMPORTED */
    public static final String TEMPORARY = "TEMPORARY";
    public static final String EXPIRED = "EXPIRED";
    public static final String DISABLED = "DISABLED";

    /**
     * Batch 16: ang iisang badge sa lahat ng listahan (Archived ay hiwalay na flag). Ayos: Disabled, Not registered,
     * Password expired, Imported (first login pending), Temporary password, Registered.
     */
    public String accountDisplay(java.time.LocalDateTime now) {
        if (isDisabled()) return DISABLED;
        String state = effectiveAccountState();
        if (NOT_REGISTERED.equals(state)) return NOT_REGISTERED;
        if (VERIFY_EMAIL.equals(state) || AWAITING_APPROVAL.equals(state)) return state;
        if (hasTemporaryPassword()) {
            if (temporaryPasswordExpired(now)) return EXPIRED;
            return IMPORTED.equals(state) ? IMPORTED : TEMPORARY;
        }
        return REGISTERED;
    }

    public String getOjtSubjectCode() { return ojtSubjectCode; }
    public void setOjtSubjectCode(String ojtSubjectCode) { this.ojtSubjectCode = ojtSubjectCode; }
    public String getOtherContacts() { return otherContacts; }
    public void setOtherContacts(String otherContacts) { this.otherContacts = otherContacts; }
    public java.time.LocalDateTime getDefaultPasswordExpiresAt() { return defaultPasswordExpiresAt; }
    public void setDefaultPasswordExpiresAt(java.time.LocalDateTime v) { this.defaultPasswordExpiresAt = v; }
    public java.time.LocalDateTime getSetupCompletedAt() { return setupCompletedAt; }
    public void setSetupCompletedAt(java.time.LocalDateTime v) { this.setupCompletedAt = v; }
    public String getRecordImportId() { return recordImportId; }
    public void setRecordImportId(String v) { this.recordImportId = v; }
    public java.time.LocalDateTime getDisabledAt() { return disabledAt; }
    public void setDisabledAt(java.time.LocalDateTime v) { this.disabledAt = v; }
    public Long getDisabledBy() { return disabledBy; }
    public void setDisabledBy(Long v) { this.disabledBy = v; }
    public String getDisabledReason() { return disabledReason; }
    public void setDisabledReason(String v) { this.disabledReason = v; }
    public java.time.LocalDateTime getEmailVerifiedAt() { return emailVerifiedAt; }
    public void setEmailVerifiedAt(java.time.LocalDateTime v) { this.emailVerifiedAt = v; }

    /** Batch 22: tapos na ang setup at naghihintay ng verification (email o coordinator) */
    public boolean isWaitingVerification() {
        String state = effectiveAccountState();
        return VERIFY_EMAIL.equals(state) || AWAITING_APPROVAL.equals(state);
    }

    public Boolean getVerifyAfterSetup() { return verifyAfterSetup; }
    public void setVerifyAfterSetup(Boolean v) { this.verifyAfterSetup = v; }
    public java.time.LocalDateTime getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(java.time.LocalDateTime v) { this.verifiedAt = v; }
    public Long getVerifiedBy() { return verifiedBy; }
    public void setVerifiedBy(Long v) { this.verifiedBy = v; }
    public String getVerificationMethod() { return verificationMethod; }
    public void setVerificationMethod(String v) { this.verificationMethod = v; }
    public java.time.LocalDateTime getVerifyLinkSentAt() { return verifyLinkSentAt; }
    public void setVerifyLinkSentAt(java.time.LocalDateTime v) { this.verifyLinkSentAt = v; }
    public String getVerifyLinkProblem() { return verifyLinkProblem; }
    public void setVerifyLinkProblem(String v) { this.verifyLinkProblem = v; }
    public java.time.LocalDateTime getVerifyLinkProblemAt() { return verifyLinkProblemAt; }
    public void setVerifyLinkProblemAt(java.time.LocalDateTime v) { this.verifyLinkProblemAt = v; }
    public int getVerifyEpoch() { return verifyEpoch == null ? 0 : verifyEpoch; }
    public void setVerifyEpoch(int v) { this.verifyEpoch = v; }
    /** Pinapatay ang lahat ng lumang waiting token ng student */
    public void bumpVerifyEpoch() { this.verifyEpoch = getVerifyEpoch() + 1; }

    /** May account at puwedeng mag-login (kung hindi naka-archive) */
    public boolean isRegistered() { return REGISTERED.equals(effectiveAccountState()); }

    public java.time.LocalDateTime getRegisteredAt() { return registeredAt; }
    public void setRegisteredAt(java.time.LocalDateTime registeredAt) { this.registeredAt = registeredAt; }

    public String getRecordSource() { return recordSource; }
    public void setRecordSource(String recordSource) { this.recordSource = recordSource; }

    public Long getRecordEncodedBy() { return recordEncodedBy; }
    public void setRecordEncodedBy(Long recordEncodedBy) { this.recordEncodedBy = recordEncodedBy; }

    public java.time.LocalDateTime getRecordEncodedAt() { return recordEncodedAt; }
    public void setRecordEncodedAt(java.time.LocalDateTime recordEncodedAt) { this.recordEncodedAt = recordEncodedAt; }

    public java.time.LocalDateTime getRecordAttestedAt() { return recordAttestedAt; }
    public void setRecordAttestedAt(java.time.LocalDateTime recordAttestedAt) { this.recordAttestedAt = recordAttestedAt; }

    public boolean isPasswordLogin() { return passwordLogin == null || passwordLogin; }
    public void setPasswordLogin(boolean passwordLogin) { this.passwordLogin = passwordLogin; }

    public Timestamp getCreatedAt() { return createdAt; }
    public void setCreatedAt(Timestamp createdAt) { this.createdAt = createdAt; }

    public Timestamp getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Timestamp updatedAt) { this.updatedAt = updatedAt; }
}