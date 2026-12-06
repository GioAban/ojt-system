package com.iodev.practicum.dto;

import java.math.BigDecimal;
import java.util.List;

public final class StudentProfileDtos {

    private StudentProfileDtos() {}

    public record Profile(
            Long id, String studentNumber, String firstname, String lastname, String email,
            String status, String semester, String coordinatorName,
            String companyName, String departmentName,
            BigDecimal renderedHours, BigDecimal trainingDuration,
            boolean mustChangePassword, boolean privacyAcknowledged,
            boolean profileRequired, ProfileDetails details,
            /* Batch 11: naghihintay na bagong email (hindi pa nakukumpirma), at kung puwedeng magpalit */
            String pendingEmail, boolean emailChangeAllowed,
            /* Batch 16: napatunayan na ba ang email (kailangan ng Forgot password) */
            boolean emailConfirmed) {}

    /** PATCH /student/profile: ang mga field na puwedeng baguhin ng student (null = hindi babaguhin) */
    public record ProfileUpdate(String firstname, String lastname, String middleInitial, String gender,
                                String birthday, String year, String contact, String address,
                                String parent, String guardian) {}

    public record EmailChangeRequest(String email, String password) {}

    public record EmailChangeSent(String sentTo) {}

    public record EmailConfirmRequest(String token) {}

    /**
     * Mga detalye para sa "Complete your profile" at Profile. course = Course code.
     * Batch 16: ojtSubjectCode = Subject code (itinatakda ng coordinator; read-only sa student);
     * contacts = lahat ng contact number, ang pangunahin (contact) muna.
     */
    public record ProfileDetails(
            String middleInitial, String gender, String year, String course,
            String contact, String birthday, String address, String parent, String guardian, String ojtSubjectCode,
            List<String> contacts) {
        public ProfileDetails(String middleInitial, String gender, String year, String course, String contact,
                              String birthday, String address, String parent, String guardian) {
            this(middleInitial, gender, year, course, contact, birthday, address, parent, guardian, null,
                    contact == null || contact.isBlank() ? List.of() : List.of(contact.trim()));
        }
    }

    public record CompanyDepartment(Long id, String name, int slots, int filled) {}

    /** skills: mga skill na hinahanap ng company (para sa pagtutugma sa skills ng student) */
    public record CompanyEntry(Long id, String name, String address, String location,
                               String contactNumber, String nature,
                               List<CompanyDepartment> departments, List<String> skills) {}

    public record CompaniesResponse(String status, boolean canApply, List<CompanyEntry> companies) {}


    /** Isang card sa Home: requirement, weekly report o DTR. scope = requirement | weekly | dtr */
    public record WorkCard(String scope, Long id, String title, String subtitle, String type,
                           String instructions, String dueDate, String status, boolean hasWork,
                           boolean closed, boolean locked, String systemKey) {}

    /**
     * semester: pangalan ng semester ng student (Batch 11: ipinapakita sa Home).
     * coordinatorName: pangalan ng coordinator (Batch 15: katabi ng semester sa Home); null kapag wala.
     * profileMissing (Batch 16): ang kulang pa sa profile, para sa paalala sa Home (contact, address, birthday, family, skills).
     */
    public record HomeResponse(String studentStatus, List<WorkCard> items, String semester, String coordinatorName,
                               List<String> profileMissing) {}

    /** Isang file o link sa loob ng isang gawain */
    public record SubmissionItem(Long id, String kind, String name, String url, Long sizeBytes) {}

    /** Buong detalye ng isang gawain para sa student (parang assignment page ng Classroom) */
    public record WorkDetail(String scope, Long id, String title, String subtitle, String type,
                             String instructions, String dueDate, String status,
                             String templateName, String templateUrl,
                             boolean canEdit, boolean canTurnIn, boolean canUnsubmit,
                             boolean needsHours, java.math.BigDecimal hours,
                             List<SubmissionItem> items,
                             boolean closed, boolean locked, boolean canComment,
                             List<SubmissionDtos.MaterialDto> materials, String systemKey) {}

    public record LinkRequest(String url, String name) {}

    public record TurnInRequest(java.math.BigDecimal hours) {}

    public record CommentRequest(String body) {}

    public record CommentItem(Long id, String author, String authorName, String body, String createdAt, boolean mine) {}

    /** Isang abiso. link ay saan ito dadalhin sa app. */
    public record NotificationItem(String key, String type, String title, String message,
                                   String createdAt, boolean unread, String link) {}

    public record NotificationsResponse(int unread, List<NotificationItem> items) {}
}
