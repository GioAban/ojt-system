package com.iodev.practicum.dto;

public class DepartmentAssignRequest {
    private Long departmentId;
    /** Opsyonal na dahilan kapag inililipat sa ibang company (Batch 9) */
    private String reason;

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    /** Batch 17: company na walang department (departmentId = null) */
    private Long companyId;
    /** Batch 17: slots kapag gagawin pa ang N/A ng company */
    private Integer slots;

    public Long getCompanyId() { return companyId; }
    public void setCompanyId(Long companyId) { this.companyId = companyId; }
    public Integer getSlots() { return slots; }
    public void setSlots(Integer slots) { this.slots = slots; }

    public Long getDepartmentId() { return departmentId; }
    public void setDepartmentId(Long departmentId) { this.departmentId = departmentId; }
}