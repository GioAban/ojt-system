package com.iodev.practicum.dto;

import java.sql.Timestamp;
import java.time.LocalDate;

public final class RequirementManagementDtos {

    private RequirementManagementDtos() {}

    public record Stats(long total, long checked, long forChecking, long invalid) {}

    public record DocumentItem(
            Long id, String title, String instructions, Timestamp dueDate,
            Timestamp createdAt, boolean archived, Stats stats, String systemKey,
            /* Built-in lang: ilan ang bukas sa kabuuang aktibong student; null sa iba */
            Integer openCount, Integer studentCount,
            /* Batch 21: "ALL", "FEMALE" o "MALE"; ilan ang kailangan nito sa ilang aktibong student;
               ilan ang walang kasarian (0 kapag "ALL") */
            String appliesTo, int applicableCount, int classSize, int noGenderCount) {}

    public record WeeklyItem(
            Long id, LocalDate dateFrom, LocalDate dateTo, Timestamp dueDate,
            Timestamp createdAt, boolean archived, Stats stats) {}

    public record DtrItem(
            Long id, String month, Timestamp dueDate,
            Timestamp createdAt, boolean archived, Stats stats) {}

    /** appliesTo: Batch 21, null = hindi binabago (para hindi ma-reset ng lumang naka-cache na app) */
    public record DocumentUpdateRequest(String title, String instructions, String dueDate, String appliesTo) {
        public DocumentUpdateRequest(String title, String instructions, String dueDate) {
            this(title, instructions, dueDate, null);
        }
    }

    /** Batch 21: bilang para sa "Who needs this?" (hint at kumpirmasyon). losing = hindi na kakailanganin,
     *  gaining = kakailanganin na, filesKept = sa losing, ilan ang may naiwang ipinasa (hindi binubura) */
    public record AudiencePreview(String appliesTo, int applicable, int total, int noGender,
                                  int losing, int gaining, int filesKept) {}

    /** Batch 21: bilang ng aktibong student ayon sa kasarian (para sa bagong requirement) */
    public record AudienceCounts(int total, int female, int male, int noGender) {}

    public record WeeklyUpdateRequest(String dateFrom, String dateTo, String dueDate) {}

    public record DtrUpdateRequest(String month, String dueDate) {}
}