package com.iodev.practicum.dto;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

public record TrackingResponse(
        Long semesterId,
        String type,
        List<RequirementColumn> requirements,
        List<StudentRow> students) {

    /** appliesTo: Batch 21, "ALL", "FEMALE" o "MALE" */
    public record RequirementColumn(Long id, String title, Timestamp dueDate, String appliesTo) {}

    public record StudentRow(
            Long id,
            String studentNumber,
            String firstname,
            String lastname,
            String middleInitial,
            String subjectCode,
            String moaStatus,
            String companyName,
            String departmentName,
            String status,
            String completedDate,
            String hiredDate,
            String jobRelated,
            String employabilityLevel,
            String predictedLevel,
            BigDecimal predictionConfidence,
            Timestamp predictedAt,
            Map<Long, String> statuses,
            // Dagdag (Batch 3): petsa/oras ng pag-deploy at period of training
            String deployedAt,
            String trainingFrom,
            String trainingTo,
            String startTrainingDate,
            String endTrainingDate,
            /* Batch 16: Student.accountDisplay */
            String accountState,
            /* Batch 16: Subject code */
            String ojtSubjectCode,
            /* Batch 21: mga requirement na hindi para sa student na ito (N/A; may naiwang status kung may file) */
            List<Long> notRequired,
            /* Sex at birth (naka-store bilang gender), para sa filter ng listahan */ String gender) {}
}