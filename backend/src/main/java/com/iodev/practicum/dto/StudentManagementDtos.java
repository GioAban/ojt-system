package com.iodev.practicum.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public class StudentManagementDtos {

    /** Isang row sa listahan ng Students page */
    public record StudentRow(
            Long id,
            String studentNumber,
            String lastname,
            String firstname,
            String middleInitial,
            String gender,
            String year,
            String contact,
            String email,
            String birthday,
            String address,
            String subjectCode,
            String status,
            boolean archived,
            String companyName,
            String departmentName,
            /* true = REGISTERED (kept for older clients; use accountState) */
            boolean registered,
            /* Batch 16: Student.accountDisplay (REGISTERED, NOT_REGISTERED, IMPORTED, TEMPORARY, EXPIRED, DISABLED)
               o PENDING (may naghihintay na registration na iuugnay dito) */
            String accountState,
            /* Batch 16: ojtSubjectCode = Subject code (ang subjectCode sa itaas ay ang Course code) */
            String ojtSubjectCode,
            String passwordExpiresAt,
            String setupCompletedAt,
            String disabledReason,
            boolean emailConfirmed,
            /* Batch 16: lahat ng contact number, ang pangunahin (contact) muna */
            List<String> contacts) {}

    public record StudentListResponse(
            Long semesterId,
            String programName,
            String programAbbreviation,
            List<StudentRow> students) {}

    /**
     * Batch 14: account = "record" (Not registered, walang login) o "login" (kailangan ang email; default password);
     * attested = kinumpirma na galing sa opisyal na talaan ng paaralan ang datos (kailangan).
     * Kaunting datos lang (Q11): walang birthday, address, parent o guardian.
     */
    public record StudentCreateRequest(
            Long semesterId,
            String studentNumber,
            String lastname,
            String firstname,
            String middleInitial,
            String gender,
            String year,
            String course,
            String email,
            String contact,
            java.math.BigDecimal requiredHours,
            String account,
            Boolean attested,
            /* Batch 16: Subject code (opsyonal) at lahat ng contact number (kapag null, ang contact lang) */
            String ojtSubjectCode,
            List<String> contacts) {
        public StudentCreateRequest(Long semesterId, String studentNumber, String lastname, String firstname,
                                    String middleInitial, String gender, String year, String course, String email,
                                    String contact, java.math.BigDecimal requiredHours, String account, Boolean attested) {
            this(semesterId, studentNumber, lastname, firstname, middleInitial, gender, year, course, email, contact,
                    requiredHours, account, attested, null, null);
        }
    }

    /** Batch 16: credentials = ang tuntunin ng pansamantalang password (walang password) kapag may login */
    public record StudentCreated(StudentRow row, com.iodev.practicum.service.StudentAccountService.Result credentials) {}

    public record DisableRequest(String reason) {}


    /** Isang pangyayari sa account; bulk = bahagi ng isang bulk na gawa */
    public record AccountEventItem(String type, String at, String actor, String detail, boolean bulk) {}

    /** Batch 14: pinagmulan ng datos (para sa note sa drawer) */
    public record RecordInfo(String accountState, String source, String encodedBy, String encodedAt,
                             String attestedAt, String registeredAt, String privacyAckAt, String privacyAckVersion) {}

    /** Inline edit ng isang field */
    public record StudentEdit(String field, String value) {}

    public record SetPasswordRequest(String password) {}

    /** Laman ng side drawer */
    public record StudentDetail(
            StudentRow student,
            String parent,
            String guardian,
            String moaStatus,
            String deployedDate,
            String startTrainingDate,
            String completedDate,
            BigDecimal renderedHours,
            BigDecimal trainingDuration,
            String companyAddress,
            String supervisorName,
            String supervisorPosition,
            String employabilityLevel,
            Map<String, Long> requirements,
            // Dagdag (Batch 3): petsa at oras ng pag-deploy, "to" ng period of training
            String deployedAt,
            String endTrainingDate,
            /* Batch 14 */
            RecordInfo record) {}

    // ---------------------------------------------------------------------
    // Registration link
    // ---------------------------------------------------------------------

    /** dueDate = yyyy-MM-dd (huling araw na bukas ang link). Bilang ng registration bawat status. */
    public record EnrollmentLinkState(
            boolean exists,
            String token,
            boolean open,
            String dueDate,
            boolean active,
            long pending,
            long verified,
            long rejected,
            long total,
            /* "Also require my approval" */
            boolean requireApproval,
            /* Hindi pa na-verify ang email */
            long awaitingEmail,
            long revoked) {}

    /** requireApproval: null = huwag baguhin */
    public record EnrollmentLinkRequest(Long semesterId, String dueDate, Boolean open, Boolean requireApproval) {}

    /** Resulta ng pag-accept/reset; ang temporaryPassword ay ang default password (ID + initials) */
    public record ApprovalResult(
            Long studentId,
            String name,
            String email,
            String temporaryPassword) {}

    public record CreateAccountRequest(String email) {}

    public record ChangePasswordRequest(String currentPassword, String newPassword) {}
}
