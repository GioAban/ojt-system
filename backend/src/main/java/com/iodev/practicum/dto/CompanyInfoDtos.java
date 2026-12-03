package com.iodev.practicum.dto;

import java.util.List;

public final class CompanyInfoDtos {

    private CompanyInfoDtos() {}

    public record CompanyInfoRow(
            Long id, String studentNumber, String firstname, String lastname, String middleInitial,
            String subjectCode, Long companyId, String companyName, Long departmentId, String departmentName,
            String address, String contactNumber, String location,
            String supervisorName, String supervisorPosition, String startDate,
            /* Saan isusulat ang pagbabago ng supervisor: "department" o "company" (immediate supervisor) */
            String supervisorEditTarget) {}

    public record CompanyInfoResponse(Long semesterId, List<CompanyInfoRow> students) {}

    /**
     * Para sa company at department: field + value. Para sa student: value lang.
     * Batch 13: previous = ang nakita ng user; kapag may laman at iba na ang nasa system, 409 STALE.
     */
    public record CompanyInfoEdit(String field, String value, String previous) {
        public CompanyInfoEdit(String field, String value) {
            this(field, value, null);
        }
    }

    public record CompanyInfoEditResult(String value, long affected) {}
}