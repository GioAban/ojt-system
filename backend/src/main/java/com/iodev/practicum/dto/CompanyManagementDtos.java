package com.iodev.practicum.dto;

import com.iodev.practicum.model.DepartmentMoaFile;

import java.util.List;

public final class CompanyManagementDtos {

    private CompanyManagementDtos() {}

    public record MoaFileItem(Long id, String name, String contentType, long size, String uploadedAt) {
        public static MoaFileItem from(DepartmentMoaFile f) {
            return new MoaFileItem(
                    f.getId(), f.getOriginalName(), f.getContentType(), f.getFileSize(),
                    f.getUploadedAt() == null ? null : f.getUploadedAt().toLocalDate().toString());
        }
    }

    public record DepartmentItem(
            Long id, String name, int slots, long filled,
            String supervisorFullname, String supervisorPosition,
            String supervisorContactNumber, String supervisorEmail,
            String status, String moaStart, String moaExpiration, boolean archived,
            List<MoaFileItem> moaFiles,
            /* Batch 11: Deployed + Completed ngayon (DeploymentQueries) */
            long deployed) {}

    public record CompanyItem(
            Long id, String name, String address, String location, String contactNumber,
            Long natureId, String nature, String description,
            String supervisorName, String supervisorPosition,
            String supervisorContactNumber, String supervisorEmail, String idType, String idNumber,
            boolean archived, long placed, int slots, List<DepartmentItem> departments, List<String> skills,
            /* Paliwanag ng "Other" (para sa Edit). Ang "nature" ay ang ipinapakita: ang paliwanag kapag Other. */
            String natureOther,
            /* Batch 11: Deployed + Completed ngayon (iisang kahulugan sa Company information at Analytics) */
            long deployed,
            /* Batch 29: null = lumang tinype na address */
            com.iodev.practicum.service.AddressRules.View addressParts) {}

    public record NatureItem(Long id, String name) {}

    /** today (Asia/Manila) at moaWarningDays: Batch 14, para sa MOA badge ng CompanyCard */
    public record CompaniesResponse(Long semesterId, List<CompanyItem> companies, List<NatureItem> natures,
                                    String today, int moaWarningDays) {
        public CompaniesResponse(Long semesterId, List<CompanyItem> companies, List<NatureItem> natures) {
            this(semesterId, companies, natures, com.iodev.practicum.service.MoaStatus.today().toString(),
                    com.iodev.practicum.service.MoaStatus.DEFAULT_WARNING_DAYS);
        }
    }

    /**
     * hasDepartments at departments: ang pagpili sa form ("Does this company have departments?").
     * Kapag null ang dalawa (lumang client), hindi ginagalaw ang mga department.
     * naSlots: slots ng N/A na department kapag walang department ang company.
     */
    public record CompanyRequest(
            Long semesterId, String name, String address, String location, String contactNumber,
            Long natureId, String description, String supervisorName, String supervisorPosition,
            String supervisorContactNumber, String supervisorEmail,
            String idType, String idNumber,
            Boolean hasDepartments, Integer naSlots, List<DepartmentRow> departments,
            List<String> skills,
            /* Kailangan kapag "Other" ang nature */
            String natureOther,
            /* Batch 29: bahagi-bahaging address; null = ang "address" na teksto (hindi binago = hindi ginagalaw) */
            com.iodev.practicum.service.AddressRules.Input addressParts,
            /* Batch 37: ang N/A (company na walang department): MOA at approval. null = hindi ginagalaw; "" = burahin */
            String naMoaStart, String naMoaExpiration, String naStatus,
            /* Batch 37: No → Yes: ilipat ang MOA dates at signed MOA files ng N/A sa unang department */
            Boolean moveNaMoa) {}

    /**
     * Isang department sa company form; id = null kapag bago. Batch 37: MOA dates ("" = burahin, null = hindi ginagalaw),
     * status (APPROVED o PENDING; null = approved gaya ng dati) at archived (null = aktibo gaya ng dati).
     */
    public record DepartmentRow(Long id, String name, Integer slots, String supervisorFullname,
                                String supervisorPosition, String supervisorContactNumber, String supervisorEmail,
                                String moaStart, String moaExpiration, String status, Boolean archived) {}

    public record DepartmentRequest(
            String name, Integer slots, String supervisorFullname, String supervisorPosition,
            String supervisorContactNumber, String supervisorEmail, String status,
            String moaStart, String moaExpiration) {}

    public record ApprovalRequest(String status) {}

    // ---------------------------------------------------------------------
    // Batch 11: Deployed students ng isang company
    // ---------------------------------------------------------------------

    /** Isang student sa company. startDate/endDate = petsa ng training; deployedAt = petsa at oras ng deploy */
    public record DeploymentRow(Long studentId, String studentNumber, String name, String section,
                                Long departmentId, String departmentName, String status,
                                String deployedAt, String startDate, String endDate) {}

    public record DeploymentDepartment(Long id, String name, int slots, long filled) {}

    /** deployed = Deployed + Completed; assigned = may company pero hindi pa deployed (Approved) */
    /**
     * Batch 17: hasDepartments = may totoong department (kailangan pumili); companySlots = slots ng company na
     * walang department (null kapag may department; exists = false kapag itatanong pa ang slots)
     */
    public record CompanyDeployments(Long companyId, String companyName, List<DeploymentDepartment> departments,
                                     List<DeploymentRow> deployed, List<DeploymentRow> assigned,
                                     boolean hasDepartments,
                                     com.iodev.practicum.service.CompanyDepartments.CompanySlots companySlots) {}

    /** Puwedeng i-deploy: Approved na walang company, o (transfer) Deployed sa ibang company */
    public record DeployableStudent(Long studentId, String studentNumber, String name, String section,
                                    String status, String currentCompany) {}

    /** Batch 17: departmentId puwedeng null (company lang); slots kapag gagawin pa ang N/A */
    public record DeployRequest(Long studentId, Long departmentId, String deployedAt, String startDate, String reason,
                                Integer slots) {
        public DeployRequest(Long studentId, Long departmentId, String deployedAt, String startDate, String reason) {
            this(studentId, departmentId, deployedAt, startDate, reason, null);
        }
    }

    public record RemoveRequest(String reason) {}

    public record RemoveResult(String status) {}
}
