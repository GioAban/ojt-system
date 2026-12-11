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
            List<String> contacts,
            /* Batch 18: para sa Advanced settings ng Students list (null kapag hindi naaangkop) */
            Long companyId,
            Long departmentId,
            String startDate,
            String endDate,
            String deployedAt,
            BigDecimal requiredHours,
            String requiredSource,
            BigDecimal programHours,
            BigDecimal renderedHours,
            Double hoursProgress,
            /* Checked / lahat ng requirement (Initial, Pre, Post), gaya ng Dashboard; null sa sagot ng isang edit */
            Integer requirementsDone,
            Integer requirementsTotal,
            /* none, valid, expiring, expired (MoaStatus) at ilang araw pa; null kapag hindi naka-place */
            String moaState,
            Integer moaDaysLeft,
            /* Batch 22: pag-verify pagkatapos ng setup; null kapag hindi kailanman tinanong (hal. dating Registered) */
            Verification verification,
            /* Batch 29: null = lumang tinype na address (o wala) */
            com.iodev.practicum.service.AddressRules.View addressParts) {}

    /**
     * Batch 22. status: WAITING_EMAIL, WAITING_YOU, VERIFIED; verifiedBy: "Email", "You", o pangalan ng ibang
     * coordinator; linkProblem: NOT_SENT o NOT_ME.
     */
    public record Verification(String status, String verifiedAt, String verifiedBy, String linkSentAt, String linkProblem) {}

    /**
     * Batch 18: Export ng Students list. ids = ang mga row na tumutugma sa filter, sa ayos na nasa screen;
     * columns = ang mga nakikitang column (o lahat).
     */
    public record StudentExportRequest(Long semesterId, List<Long> ids, List<String> columns, String format) {}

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

    /**
     * Batch 16: bulk sa Students list. ids hanggang 500; reason para sa disable; course/ojtSubjectCode/year para sa fields
     * (null o walang laman = huwag baguhin).
     */
    public record BulkRequest(List<Long> ids, String reason, String course, String ojtSubjectCode, String year) {}

    /** Isang id sa bulk: ok + bagong kalagayan, o ang dahilan kung bakit hindi (walang nilalaktawan nang tahimik) */
    public record BulkItem(Long id, String name, boolean ok, String status, String reason, Boolean emailSent) {}

    public record BulkResult(int done, int skipped, List<String> problems, List<BulkItem> results, int emailsNotSent) {}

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
            RecordInfo record,
            /* Batch 38: version ng profile photo; null = walang photo */
            String photoVersion) {}

    /** Resulta ng pag-accept/reset; ang temporaryPassword ay ang default password (ID + initials) */
    public record ApprovalResult(
            Long studentId,
            String name,
            String email,
            String temporaryPassword) {}

    public record CreateAccountRequest(String email) {}

    public record ChangePasswordRequest(String currentPassword, String newPassword) {}
}
