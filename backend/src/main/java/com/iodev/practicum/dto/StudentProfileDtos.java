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
            String pendingEmail, boolean emailChangeAllowed) {}

    /** PATCH /student/profile: ang mga field na puwedeng baguhin ng student (null = hindi babaguhin) */
    public record ProfileUpdate(String firstname, String lastname, String middleInitial, String gender,
                                String birthday, String year, String contact, String address,
                                String parent, String guardian) {}

    public record EmailChangeRequest(String email, String password) {}

    public record EmailChangeSent(String sentTo) {}

    public record EmailConfirmRequest(String token) {}

    /** Mga detalye para sa "Complete your profile" (ang unang 5 ay read-only doon) */
    public record ProfileDetails(
            String middleInitial, String gender, String year, String course,
            String contact, String birthday, String address, String parent, String guardian) {}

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
     */
    public record HomeResponse(String studentStatus, List<WorkCard> items, String semester, String coordinatorName) {}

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
