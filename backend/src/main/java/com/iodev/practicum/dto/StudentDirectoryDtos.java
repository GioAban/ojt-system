package com.iodev.practicum.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Batch 19: ang Companies directory ng student (basa lang). SADYANG walang field dito para sa supervisor,
 * contact person, telepono, email, MOA (file o petsa), ibang student, o anumang internal na field. Huwag
 * gamitin dito ang mga DTO ng coordinator; magdagdag lang ng field na pampubliko (tingnan ang plan-batch-19).
 */
public final class StudentDirectoryDtos {

    private StudentDirectoryDtos() {}

    /**
     * availability: OPEN, ALMOST_FULL, FULL, NO_SLOTS.
     * Amendment 2: matchedSkills, matchLevel (NONE, SOME, GOOD, STRONG) at bestMatch ay para sa student na
     * tumitingin LANG; wala sa JSON kapag walang skills ang student o ang company (NON_NULL).
     */
    public record DirectoryDepartment(Long id, String name, int slots, int filled, int open, String availability,
                                      @JsonInclude(JsonInclude.Include.NON_NULL) List<String> matchedSkills,
                                      @JsonInclude(JsonInclude.Include.NON_NULL) String matchLevel,
                                      @JsonInclude(JsonInclude.Include.NON_NULL) Boolean bestMatch) {}

    /**
     * departments ay walang laman kapag company lang (walang department); ang slots ay sa company mismo.
     * Amendment 2: matchedSkills, matchLevel at recommended (GOOD o STRONG at may bakante) ay wala sa JSON kapag
     * walang skills ang student o ang company.
     */
    public record DirectoryCompany(Long id, String name, String initials, String industry, String address,
                                   String location, String description, List<String> skills, boolean partner,
                                   int slots, int filled, int open, String availability,
                                   List<DirectoryDepartment> departments,
                                   @JsonInclude(JsonInclude.Include.NON_NULL) List<String> matchedSkills,
                                   @JsonInclude(JsonInclude.Include.NON_NULL) String matchLevel,
                                   @JsonInclude(JsonInclude.Include.NON_NULL) Boolean recommended) {}

    /** hasSkills: kung may skills ang student na tumitingin (para sa paalalang "Add your skills") */
    public record DirectoryList(String semester, String updatedAt, boolean hasSkills, List<DirectoryCompany> companies) {}
}
