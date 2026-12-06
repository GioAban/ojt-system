package com.iodev.practicum.dto;

import java.util.List;
import java.util.Map;

/**
 * Mga buod (aggregate) para sa Analytics ng coordinator at sa "Activity this semester" ng Dashboard.
 * Walang pangalan ng student; bilang lang.
 */
public final class AnalyticsDtos {

    private AnalyticsDtos() {}

    /** Isang bahagi ng donut/bar: key (para sa kulay/config), label (ipinapakita), value */
    public record Slice(String key, String label, double value) {}

    /** Isang bar na may patong-patong na bahagi (stacked): label at bilang kada key */
    public record Stack(String label, Map<String, Double> values) {}

    public record CompanyOption(Long id, String name) {}

    /** sections = mga Course code; subjectCodes (Batch 16) = mga Subject code */
    public record Filters(List<String> sections, List<CompanyOption> companies, List<String> subjectCodes) {
        public Filters(List<String> sections, List<CompanyOption> companies) {
            this(sections, companies, List.of());
        }
    }

    // ---------------------------------------------------------------------
    // Saklaw (scope): All time, isang school year, o isang semester
    // ---------------------------------------------------------------------

    public record SemesterOption(Long id, String name, String schoolYear) {}

    /** key = "2025-2026" o "unspecified" */
    public record SchoolYearOption(String key, String label, List<Long> semesterIds) {}

    /** Pinakabago ang una */
    public record Scopes(List<SchoolYearOption> schoolYears, List<SemesterOption> semesters) {}

    /** kind = all, year, semester */
    public record ScopeInfo(String kind, String label, int semesters) {}

    public record Kpis(
            long students,
            /* Bilang noong naunang semester ng coordinator; null kapag hindi isang semester o may filter */
            Long previousStudents,
            long sections,
            long placed,
            /* Karaniwang % ng required hours (0-100); null kapag walang may training duration */
            Double hoursAvgPct,
            long hoursBase,
            long noRequiredHours,
            long reqChecked,
            long reqExpected,
            long completed,
            long uniqueStudents,
            long semesters,
            /* Approved, Deployed o Completed: ang hinahatian ng placement rate (Batch 12) */
            long approvedOrHigher) {}

    public record Overview(ScopeInfo scope, Kpis kpis, List<Slice> byStatus, List<Slice> bySection, List<Slice> bySex,
                           List<Slice> byYear, List<Stack> statusBySection) {}

    // ---------------------------------------------------------------------
    // On time vs late (parehong kahulugan ng Dashboard)
    // ---------------------------------------------------------------------

    public record TimelinessTotals(long onTime, long late, long missing, long notYetDue) {}

    /** timeliness: bawat requirement, keys onTime, late, missing, notYetDue */
    public record Requirements(List<Stack> timeliness, TimelinessTotals requirements, TimelinessTotals dtr) {}

    public record SectionHours(String section, double rendered, double required) {}

    public record Hours(List<Slice> progressBuckets, List<SectionHours> bySection, List<Slice> ratings) {}

    public record ScoreBucket(String bucket, long midterm, long fin) {}

    public record Criterion(String name, double pct, long count) {}

    public record Evaluations(List<ScoreBucket> scoreBuckets, List<Criterion> criteriaMidterm,
                              List<Criterion> criteriaFinal) {}

    public record Companies(List<Slice> perCompany, long noCompany, List<Slice> byNature, List<Slice> skills,
                            List<Slice> prediction) {}

    // ---------------------------------------------------------------------
    // Trends kada semester (paghahambing)
    // ---------------------------------------------------------------------

    public record TrendRow(Long semesterId, String semester, String schoolYear, long students, long placed,
                           long completed, Double placementPct, Double completionPct, Double hoursAvgPct,
                           Double reqDonePct, Double midtermAvg, Double finalAvg, long companies, long registrations,
                           long accountsCreated, long approvedOrHigher) {}

    public record Trends(List<TrendRow> rows) {}

    // ---------------------------------------------------------------------
    // Dashboard: gawain ngayong semester
    // ---------------------------------------------------------------------

    public record Heatmap(List<String> rows, List<String> weeks, List<List<Long>> cells) {}

    public record MonthHours(String month, double hours) {}

    public record WeekCount(String week, long count) {}

    public record Funnel(long registered, long emailVerified, long accountCreated, long manual) {}

    public record Registrations(List<Slice> byStatus, List<WeekCount> perWeek, Funnel funnel) {}

    public record Activity(List<Stack> perRequirement, Heatmap heatmap, List<MonthHours> perMonth, List<Stack> dtrStatus,
                           List<Stack> weekly, List<Slice> weeklyOverall, List<Stack> evaluationStatus,
                           List<Slice> requests, boolean accepting, List<Slice> applications,
                           Registrations registrations, boolean manualVerification) {}
}
