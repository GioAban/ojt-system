package com.iodev.practicum.dto;

public class DepartmentAssignRequest {
    private Long departmentId;
    /** Opsyonal na dahilan kapag inililipat sa ibang company (Batch 9) */
    private String reason;

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public Long getDepartmentId() { return departmentId; }
    public void setDepartmentId(Long departmentId) { this.departmentId = departmentId; }
}