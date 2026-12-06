import { useState, type ReactNode } from "react";
import {
  BadgeCheck, BarChart3, Building2, CalendarClock, ChartPie, ClipboardCheck, Clock, FileCheck2, FileWarning,
  GraduationCap, Grid3x3, Layers, ListChecks, Sparkles, Star, Table2, TrendingUp, UserPlus, Users,
} from "lucide-react";
import { shortSemester, stackRows, total, weekLabel, type SectionState } from "@/lib/analytics";
import {
  CHART_GRID, SUBMISSION_KEYS, SUBMISSION_STATUS, TIMING, TIMING_KEYS, TONE, single, statusConfig, toneOf,
} from "@/lib/charts/config";
import { formatCount, formatPercent, percentOf } from "@/lib/charts/format";
import type {
  ActivityData, CompaniesData, EvaluationsData, HoursData, Overview, RequirementsData, Slice, Stack, TrendRow, TrendsData,
} from "@/types/analytics";
import type { CoordinatorDashboard, Timeliness } from "@/types/dashboard";
import { ChartCard, type CardState, type TableData } from "@/components/charts/ChartCard";
import { AreaTrend, BarsH, BarsV, Donut, Heatmap, ShareBar, StackedBars } from "@/components/charts/charts";
import { Button } from "@/components/ui/button";

/**
 * Mga chart ng Analytics (buod ng maraming semester) at ng Dashboard (ngayong semester). Iisang ChartCard at iisang
 * hanay ng chart (components/charts) para pareho ang itsura; ang pamagat at "!" ay galing sa lib/metrics/definitions.
 * Batch 12: inalis ang mga umuulit (Weekly report status donut, Semester comparison bilang hiwalay na table,
 * Placement status donut at Students by section na nasa Placement status by section na, Verification funnel na nasa
 * Registrations na).
 */

// ---------------------------------------------------------------------------
// Maliliit na tulong
// ---------------------------------------------------------------------------

function sliceTable(slices: Slice[], first: string, second = "Count"): TableData {
  return { columns: [first, second], rows: slices.map((s) => [s.label, s.value]) };
}

function sliceSummary(slices: { label: string; value: number }[]) {
  return slices.map((s) => `${s.label}: ${s.value}`).join(", ");
}

function stackTable(stacks: Stack[], first: string): TableData {
  return {
    columns: [first, ...SUBMISSION_KEYS.map((k) => SUBMISSION_STATUS[k].label)],
    rows: stacks.map((s) => [s.label, ...SUBMISSION_KEYS.map((k) => s.values[k] ?? 0)]),
  };
}

function stackEmpty(stacks: Stack[]) {
  return stacks.length === 0 || stacks.every((s) => Object.values(s.values).every((v) => !v));
}

const asRows = (slices: { label: string; value: number }[]) => slices.map((s) => ({ label: s.label, value: s.value }));

/** "For Approval" -> "forApproval" (gaya ng AnalyticsService.key) */
function keyOf(label: string) {
  const parts = label.trim().toLowerCase().split(/[^a-z0-9]+/).filter(Boolean);
  return parts.map((p, i) => (i === 0 ? p : p[0].toUpperCase() + p.slice(1))).join("") || "other";
}

function cardState<T>(state: SectionState<T>, empty?: boolean): CardState {
  return { loading: state.loading && !state.data, error: state.data ? undefined : state.error || undefined, onRetry: state.reload, empty };
}

/** Pamagat ng bawat bahagi ng page */
function SectionTitle({ title, note, actions }: { title: string; note?: string; actions?: ReactNode }) {
  return (
    <div className="mb-3 mt-8 flex flex-wrap items-center gap-x-3 gap-y-1 border-b pb-2">
      <h2 className="text-base font-semibold">{title}</h2>
      {note && <p className="text-xs text-muted-foreground">{note}</p>}
      {actions && <div className="ml-auto">{actions}</div>}
    </div>
  );
}

const COUNT = single("value", "Students");

// ===========================================================================
// ANALYTICS (buod)
// ===========================================================================

/** Trends kada semester; isang "View all as table" para sa eksaktong bilang ng lahat */
export function TrendsSection({ state }: { state: SectionState<TrendsData> }) {
  const [asTable, setAsTable] = useState(false);
  const d = state.data;
  const rows = d?.rows ?? [];
  const data = rows.map((r) => ({ ...r, label: r.semester })) as unknown as Record<string, string | number>[];
  const few = !!d && rows.length < 2;
  const common = cardState(state, !!d && rows.length === 0);
  const table = (cols: string[], pick: (r: TrendRow) => (string | number)[]): TableData | undefined =>
    d ? { columns: ["Semester", ...cols], rows: rows.map((r) => [r.semester, ...pick(r)]) } : undefined;
  return (
    <>
      <SectionTitle title="Trends by semester"
        note={few ? "Only one semester in this scope. Choose All time or a school year to compare semesters." : "Compare semesters side by side."}
        actions={rows.length > 0 && (
          <Button type="button" variant="outline" size="sm" aria-pressed={asTable} onClick={() => setAsTable((v) => !v)}>
            <Table2 className="h-4 w-4" /> {asTable ? "Show charts" : "View all as table"}
          </Button>
        )} />
      {asTable && rows.length > 0 ? <SemesterTable rows={rows} /> : (
        <div className={CHART_GRID}>
          <ChartCard metric="trendStudents" icon={Users} state={common} table={table(["Students"], (r) => [r.students])}>
            {d && <BarsV data={data} xKey="label" series={["students"]} formatX={shortSemester} longLabels
              config={single("students", "Students")} />}
          </ChartCard>
          <ChartCard metric="trendPlacementCompletion" icon={TrendingUp} state={common}
            table={table(["Placement %", "Completion %"], (r) => [formatPercent(r.placementPct), formatPercent(r.completionPct)])}>
            {d && <BarsV data={data} xKey="label" series={["placementPct", "completionPct"]} formatX={shortSemester} unit="percent" longLabels
              config={{ placementPct: { label: "Placement %", color: TONE.series }, completionPct: { label: "Completion %", color: TONE.good } }} />}
          </ChartCard>
          <ChartCard metric="trendHoursRequirements" icon={Clock} state={common}
            table={table(["Hours %", "Requirements done %"], (r) => [formatPercent(r.hoursAvgPct), formatPercent(r.reqDonePct)])}>
            {d && <BarsV data={data} xKey="label" series={["hoursAvgPct", "reqDonePct"]} formatX={shortSemester} unit="percent" longLabels
              config={{ hoursAvgPct: { label: "Hours %", color: TONE.series }, reqDonePct: { label: "Requirements done %", color: TONE.good } }} />}
          </ChartCard>
          <ChartCard metric="trendEvaluationAverages" icon={BarChart3}
            state={{ ...common, empty: !!d && rows.every((r) => r.midtermAvg == null && r.finalAvg == null) }}
            table={table(["Midterm", "Final"], (r) => [r.midtermAvg ?? "–", r.finalAvg ?? "–"])}>
            {d && <BarsV data={data} xKey="label" series={["midtermAvg", "finalAvg"]} formatX={shortSemester} longLabels
              config={{ midtermAvg: { label: "Midterm", color: TONE.neutral }, finalAvg: { label: "Final", color: TONE.series } }} />}
          </ChartCard>
          <ChartCard metric="trendCompaniesRegistrations" icon={Building2} state={common}
            table={table(["Companies", "Registrations", "Accounts created"], (r) => [r.companies, r.registrations, r.accountsCreated])}>
            {d && <BarsV data={data} xKey="label" series={["companies", "registrations", "accountsCreated"]} formatX={shortSemester} longLabels
              config={{
                companies: { label: "Companies", color: TONE.series },
                registrations: { label: "Registrations", color: TONE.neutral },
                accountsCreated: { label: "Accounts created", color: TONE.good },
              }} />}
          </ChartCard>
        </div>
      )}
    </>
  );
}

/** Lahat ng bilang ng Trends bilang isang table, isang row bawat semester */
function SemesterTable({ rows }: { rows: TrendRow[] }) {
  const head = ["Semester", "Students", "Placed", "Completed", "Placement", "Completion", "Hours", "Req. done", "Midterm", "Final",
    "Companies", "Registrations", "Accounts"];
  return (
    <div className="rounded-xl border bg-card">
      <div className="overflow-x-auto">
        <table className="w-full min-w-[860px] text-sm">
          <caption className="sr-only">Numbers for each semester in the scope</caption>
          <thead>
            <tr className="border-b text-left text-xs text-muted-foreground">
              {head.map((h, i) => <th key={h} scope="col" className={i === 0 ? "px-4 py-2 font-medium" : "px-3 py-2 text-right font-medium"}>{h}</th>)}
            </tr>
          </thead>
          <tbody className="tabular-nums">
            {rows.map((r) => (
              <tr key={r.semesterId} className="border-b last:border-0">
                <th scope="row" className="px-4 py-2 text-left font-medium">{r.semester}</th>
                {[r.students, r.placed, r.completed, formatPercent(r.placementPct), formatPercent(r.completionPct), formatPercent(r.hoursAvgPct),
                  formatPercent(r.reqDonePct), r.midtermAvg ?? "–", r.finalAvg ?? "–", r.companies, r.registrations, r.accountsCreated].map((v, i) => (
                  <td key={i} className="px-3 py-2 text-right">{v}</td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
}

export function StudentsSection({ state }: { state: SectionState<Overview> }) {
  const o = state.data;
  // Unang bar = lahat ng section (ito ang dating Placement status donut); haba ng bar = bilang ng student (dating Students by section)
  const statusKeys = o?.byStatus.map((b) => b.key) ?? [];
  const totals = o ? { label: "All subject codes", ...Object.fromEntries(o.byStatus.map((b) => [b.key, b.value])) } : null;
  const perSection = o?.statusBySection.map((s) => ({ label: s.label, ...Object.fromEntries(o.byStatus.map((b) => [b.key, s.values[b.label] ?? 0])) })) ?? [];
  return (
    <>
      <SectionTitle title="Students" />
      <div className={CHART_GRID}>
        <ChartCard metric="placementBySection" icon={Layers} wide
          state={cardState(state, !!o && total(o.byStatus) === 0)}
          summary={o ? `All subject codes: ${sliceSummary(o.byStatus)}` : undefined}
          table={o ? {
            columns: ["Subject code", ...o.byStatus.map((s) => s.label), "Total"],
            rows: [
              ["All subject codes", ...o.byStatus.map((b) => b.value), total(o.byStatus)],
              ...o.statusBySection.map((s) => [s.label, ...o.byStatus.map((b) => s.values[b.label] ?? 0),
                o.byStatus.reduce((n, b) => n + (s.values[b.label] ?? 0), 0)]),
            ],
          } : undefined}>
          {o && totals && (
            <StackedBars data={[totals, ...perSection]} config={statusConfig(o.byStatus, "Students")} keys={statusKeys} horizontal labelWidth={100} />
          )}
        </ChartCard>
        <ChartCard metric="studentsBySex" icon={Users} state={cardState(state, !!o && o.bySex.length === 0)}
          table={o ? sliceTable(o.bySex, "Sex", "Students") : undefined} summary={o ? sliceSummary(o.bySex) : undefined}>
          {o && <BarsH data={asRows(o.bySex)} config={COUNT} labelWidth={90} />}
        </ChartCard>
        <ChartCard metric="studentsByYear" icon={GraduationCap} state={cardState(state, !!o && o.byYear.length === 0)}
          table={o ? sliceTable(o.byYear, "Year", "Students") : undefined} summary={o ? sliceSummary(o.byYear) : undefined}>
          {o && <BarsH data={asRows(o.byYear)} config={COUNT} labelWidth={90} />}
        </ChartCard>
      </div>
    </>
  );
}

/** On time vs late: parehong kahulugan at bilang ng Dashboard */
export function TimelinessSection({ state }: { state: SectionState<RequirementsData> }) {
  const d = state.data;
  const t = d?.requirements;
  return (
    <>
      <SectionTitle title="Requirements" note="Pre- and post-deployment requirements." />
      <div className={CHART_GRID}>
        <ChartCard metric="onTimeVsLate" icon={CalendarClock} wide state={cardState(state, !!d && stackEmpty(d.timeliness))}
          footer={t ? `In total: ${t.onTime} on time, ${t.late} late, ${t.missing} missing, ${t.notYetDue} not yet due.` : undefined}
          table={d ? {
            columns: ["Requirement", ...TIMING_KEYS.map((k) => TIMING[k].label)],
            rows: d.timeliness.map((r) => [r.label, ...TIMING_KEYS.map((k) => r.values[k] ?? 0)]),
          } : undefined}>
          {d && <StackedBars data={stackRows(d.timeliness)} keys={TIMING_KEYS} horizontal labelWidth={130} config={TIMING} />}
        </ChartCard>
      </div>
    </>
  );
}

export function OutcomeHoursSection({ state }: { state: SectionState<HoursData> }) {
  const d = state.data;
  return (
    <>
      <SectionTitle title="Hours" />
      <div className={CHART_GRID}>
        <ChartCard metric="hoursBuckets" icon={Clock} state={cardState(state, !!d && total(d.progressBuckets) === 0)}
          table={d ? sliceTable(d.progressBuckets, "Progress", "Students") : undefined}
          summary={d ? sliceSummary(d.progressBuckets) : undefined}>
          {d && <BarsH data={asRows(d.progressBuckets)} config={COUNT} labelWidth={120}
            tones={d.progressBuckets.map((b) => toneOf(b.key))} />}
        </ChartCard>
        <ChartCard metric="avgHoursBySection" icon={BarChart3} state={cardState(state, !!d && d.bySection.length === 0)}
          table={d ? { columns: ["Subject code", "Rendered", "Required"], rows: d.bySection.map((s) => [s.section, s.rendered, s.required]) } : undefined}>
          {d && (
            <BarsV data={d.bySection.map((s) => ({ section: s.section, rendered: s.rendered, required: s.required }))}
              xKey="section" series={["rendered", "required"]} unit="hours" longLabels
              config={{ rendered: { label: "Rendered", color: TONE.series }, required: { label: "Required", color: TONE.neutral } }} />
          )}
        </ChartCard>
        {(state.loading || (d && d.ratings.length > 0)) && (
          <ChartCard metric="supervisorRatings" icon={Star} state={cardState(state)}
            table={d ? sliceTable(d.ratings, "Rating", "Reports") : undefined} summary={d ? sliceSummary(d.ratings) : undefined}>
            {d && <BarsV data={asRows(d.ratings)} config={single("value", "Reports")} xKey="label" series={["value"]} />}
          </ChartCard>
        )}
      </div>
    </>
  );
}

export function EvaluationScoresSection({ state }: { state: SectionState<EvaluationsData> }) {
  const d = state.data;
  const pctConfig = single("pct", "Average %");
  return (
    <>
      <SectionTitle title="Evaluations" />
      <div className={CHART_GRID}>
        <ChartCard metric="scoreRanges" icon={BarChart3} state={cardState(state, !!d && d.scoreBuckets.every((b) => b.midterm + b.fin === 0))}
          table={d ? { columns: ["Score", "Midterm", "Final"], rows: d.scoreBuckets.map((b) => [b.bucket, b.midterm, b.fin]) } : undefined}>
          {d && (
            <BarsV data={d.scoreBuckets} xKey="bucket" series={["midterm", "fin"]} longLabels
              config={{ midterm: { label: "Midterm", color: TONE.neutral }, fin: { label: "Final", color: TONE.series } }} />
          )}
        </ChartCard>
        <ChartCard metric="criteriaMidterm" icon={Sparkles} state={cardState(state, !!d && d.criteriaMidterm.length === 0)}
          table={d ? { columns: ["Criterion", "Average %"], rows: d.criteriaMidterm.map((c) => [c.name, c.pct]) } : undefined}>
          {d && <BarsH data={d.criteriaMidterm.map((c) => ({ label: c.name, pct: c.pct }))} valueKey="pct" labelWidth={140} unit="percent" config={pctConfig} />}
        </ChartCard>
        <ChartCard metric="criteriaFinal" icon={Sparkles} state={cardState(state, !!d && d.criteriaFinal.length === 0)}
          table={d ? { columns: ["Criterion", "Average %"], rows: d.criteriaFinal.map((c) => [c.name, c.pct]) } : undefined}>
          {d && <BarsH data={d.criteriaFinal.map((c) => ({ label: c.name, pct: c.pct }))} valueKey="pct" labelWidth={140} unit="percent" config={pctConfig} />}
        </ChartCard>
      </div>
    </>
  );
}

export function CompaniesSkillsSection({ state }: { state: SectionState<CompaniesData> }) {
  const d = state.data;
  return (
    <>
      <SectionTitle title="Companies and skills" />
      <div className={CHART_GRID}>
        <ChartCard metric="studentsPerCompany" icon={Building2} wide state={cardState(state, !!d && d.perCompany.length === 0)}
          footer={d && d.noCompany > 0 ? `${d.noCompany} student${d.noCompany === 1 ? " has" : "s have"} no company yet.` : undefined}
          table={d ? sliceTable(d.perCompany, "Company", "Students") : undefined}>
          {d && <BarsH data={asRows(d.perCompany)} config={COUNT} labelWidth={170} />}
        </ChartCard>
        <ChartCard metric="companiesByNature" icon={Building2} state={cardState(state, !!d && d.byNature.length === 0)}
          table={d ? sliceTable(d.byNature, "Nature", "Companies") : undefined}>
          {d && <BarsH data={asRows(d.byNature)} config={single("value", "Companies")} />}
        </ChartCard>
        {(state.loading || (d && d.skills.length > 0)) && (
          <ChartCard metric="topSkills" icon={Sparkles} state={cardState(state)} table={d ? sliceTable(d.skills, "Skill", "Students") : undefined}>
            {d && <BarsH data={asRows(d.skills)} config={COUNT} />}
          </ChartCard>
        )}
        {d && d.prediction.length > 0 && (
          <ChartCard metric="predictedEmployability" icon={TrendingUp} table={sliceTable(d.prediction, "Level", "Students")}
            summary={sliceSummary(d.prediction)}>
            <Donut data={d.prediction} config={statusConfig(d.prediction, "Students")} centerLabel="Students" />
          </ChartCard>
        )}
      </div>
    </>
  );
}

// ===========================================================================
// DASHBOARD (ngayong semester)
// ===========================================================================

function timingRow(t: Timeliness) {
  return { onTime: t.onTime, late: t.late, missing: t.missing, notYetDue: t.notYetDue };
}

function timingFooter(t: Timeliness) {
  const all = t.onTime + t.late + t.missing + t.notYetDue;
  return TIMING_KEYS.map((k) => `${TIMING[k].label} ${formatCount(t[k])} (${percentOf(t[k], all)}%)`).join(" · ");
}

/** Mga chart ng /coordinator/dashboard: status, progress, at on time vs late */
export function GlanceSection({ data }: { data: CoordinatorDashboard }) {
  const s = data.submissions;
  const status = data.status.map((b) => ({ key: keyOf(b.label), label: b.label, value: b.count }));
  const reqEmpty = Object.values(timingRow(s.requirements)).every((v) => !v);
  const dtrEmpty = Object.values(timingRow(s.dtr)).every((v) => !v);
  return (
    <>
      <SectionTitle title="This semester at a glance" />
      <div className={CHART_GRID}>
        <ChartCard metric="studentStatus" icon={ChartPie} table={sliceTable(status, "Status", "Students")} summary={sliceSummary(status)}>
          <BarsH data={asRows(status)} config={COUNT} labelWidth={100} tones={status.map((b) => toneOf(b.key))} />
        </ChartCard>
        <ChartCard metric="progressDistribution" icon={TrendingUp}
          table={{ columns: ["Progress", "Students"], rows: data.progressBuckets.map((b) => [b.label, b.count]) }}
          summary={data.progressBuckets.map((b) => `${b.label}: ${b.count}`).join(", ")}>
          <BarsH data={data.progressBuckets.map((b) => ({ label: b.label, value: b.count }))} config={COUNT} labelWidth={80}
            tones={["problem", "waiting", "series", "good"]} />
        </ChartCard>
        <ChartCard metric="mostMissing" icon={FileWarning} list
          state={{ empty: s.mostMissing.length === 0, emptyText: "Nothing is missing." }}>
          <ul className="flex flex-col gap-2 text-sm">
            {s.mostMissing.map((m) => (
              <li key={`${m.kind}-${m.title}`} className="flex items-baseline justify-between gap-3">
                <span className="min-w-0 truncate" title={m.title}>{m.title}</span>
                <span className="shrink-0 tabular-nums text-muted-foreground">
                  <span className="font-medium text-[var(--chart-4)]">{m.missing}</span> missing
                </span>
              </li>
            ))}
          </ul>
        </ChartCard>
        <ChartCard metric="submissionsRequirements" icon={ListChecks} state={{ empty: reqEmpty }} footer={timingFooter(s.requirements)}
          table={{ columns: ["Timing", "Items"], rows: TIMING_KEYS.map((k) => [TIMING[k].label, s.requirements[k]]) }}>
          <ShareBar data={timingRow(s.requirements)} config={TIMING} keys={TIMING_KEYS} />
        </ChartCard>
        <ChartCard metric="submissionsDtr" icon={ClipboardCheck} state={{ empty: dtrEmpty }} footer={timingFooter(s.dtr)}
          table={{ columns: ["Timing", "DTRs"], rows: TIMING_KEYS.map((k) => [TIMING[k].label, s.dtr[k]]) }}>
          <ShareBar data={timingRow(s.dtr)} config={TIMING} keys={TIMING_KEYS} />
        </ChartCard>
      </div>
    </>
  );
}

/** Lahat ng chart ng "Activity this semester" sa Dashboard (isang request: /analytics/activity) */
export function ActivitySections({ state }: { state: SectionState<ActivityData> }) {
  const d = state.data;
  const reg = d?.registrations;
  const weeklyTotal = d ? d.weekly.reduce<Record<string, number>>((acc, w) => {
    for (const k of SUBMISSION_KEYS) acc[k] = (acc[k] ?? 0) + (w.values[k] ?? 0);
    return acc;
  }, {}) : null;
  const regRows = reg ? reg.byStatus.map((s) => ({ ...s })) : [];
  return (
    <>
      <SectionTitle title="Requirements this semester" />
      <div className={CHART_GRID}>
        <ChartCard metric="statusPerRequirement" icon={FileCheck2} wide state={cardState(state, !!d && stackEmpty(d.perRequirement))}
          table={d ? stackTable(d.perRequirement, "Requirement") : undefined}>
          {d && <StackedBars data={stackRows(d.perRequirement)} config={SUBMISSION_STATUS} keys={SUBMISSION_KEYS} horizontal labelWidth={130} />}
        </ChartCard>
        <ChartCard metric="uploadsByWeek" icon={Grid3x3} state={cardState(state, !!d && d.heatmap.weeks.length === 0)}
          table={d ? {
            columns: ["Week of", ...d.heatmap.rows],
            rows: d.heatmap.weeks.map((w, i) => [weekLabel(w), ...d.heatmap.rows.map((_, r) => d.heatmap.cells[r]?.[i] ?? 0)]),
          } : undefined}>
          {d && <Heatmap rows={d.heatmap.rows} columns={d.heatmap.weeks} cells={d.heatmap.cells} formatColumn={weekLabel} />}
        </ChartCard>
      </div>

      <SectionTitle title="DTR and weekly reports" />
      <div className={CHART_GRID}>
        <ChartCard metric="hoursPerMonth" icon={TrendingUp} state={cardState(state, !!d && d.perMonth.every((m) => m.hours === 0))}
          table={d ? { columns: ["Month", "Hours"], rows: d.perMonth.map((m) => [m.month, m.hours]) } : undefined}>
          {d && <AreaTrend data={d.perMonth} xKey="month" yKey="hours" unit="hours" config={single("hours", "Hours")} />}
        </ChartCard>
        <ChartCard metric="dtrStatusPerMonth" icon={ClipboardCheck} state={cardState(state, !!d && stackEmpty(d.dtrStatus))}
          table={d ? stackTable(d.dtrStatus, "Month") : undefined}>
          {d && <StackedBars data={stackRows(d.dtrStatus)} config={SUBMISSION_STATUS} keys={SUBMISSION_KEYS} />}
        </ChartCard>
        <ChartCard metric="evaluationStatus" icon={BadgeCheck} state={cardState(state, !!d && stackEmpty(d.evaluationStatus))}
          table={d ? stackTable(d.evaluationStatus, "Evaluation") : undefined}>
          {d && <StackedBars data={stackRows(d.evaluationStatus)} config={SUBMISSION_STATUS} keys={SUBMISSION_KEYS} />}
        </ChartCard>
        <ChartCard metric="weeklyPerWeek" icon={Layers} wide state={cardState(state, !!d && stackEmpty(d.weekly))}
          footer={weeklyTotal ? `All weeks: ${SUBMISSION_KEYS.map((k) => `${formatCount(weeklyTotal[k] ?? 0)} ${SUBMISSION_STATUS[k].label.toLowerCase()}`).join(", ")}.` : undefined}
          table={d ? stackTable(d.weekly.map((w) => ({ ...w, label: weekLabel(w.label) })), "Week of") : undefined}>
          {d && <StackedBars data={stackRows(d.weekly)} config={SUBMISSION_STATUS} keys={SUBMISSION_KEYS} formatX={weekLabel} />}
        </ChartCard>
      </div>

      <SectionTitle title="Companies and registrations this semester" />
      <div className={CHART_GRID}>
        <ChartCard metric="companyRequests" icon={ChartPie} state={cardState(state, !!d && total(d.requests) === 0)}
          footer={d ? `Accepting new requests: ${d.accepting ? "Yes" : "No"}.` : undefined}
          table={d ? sliceTable(d.requests, "Status", "Requests") : undefined} summary={d ? sliceSummary(d.requests) : undefined}>
          {d && <Donut data={d.requests} config={statusConfig(d.requests, "Requests")} centerLabel="Requests" />}
        </ChartCard>
        <ChartCard metric="applications" icon={ChartPie} state={cardState(state, !!d && total(d.applications) === 0)}
          table={d ? sliceTable(d.applications, "Status", "Applications") : undefined} summary={d ? sliceSummary(d.applications) : undefined}>
          {d && <Donut data={d.applications} config={statusConfig(d.applications, "Applications")} centerLabel="Applications" />}
        </ChartCard>
        <ChartCard metric="registrationsByStatus" icon={UserPlus} state={cardState(state, !!reg && total(reg.byStatus) === 0)}
          footer={reg ? (
            <>
              From {reg.funnel.registered} registration{reg.funnel.registered === 1 ? "" : "s"}: {reg.funnel.emailVerified}{" "}
              {d?.manualVerification ? "verified" : "verified their email"}, {reg.funnel.accountCreated} have an account
              {reg.funnel.manual > 0 ? `, ${reg.funnel.manual} verified by you` : ""}.
            </>
          ) : undefined}
          table={reg ? {
            columns: ["Status", "Registrations"],
            rows: [...regRows.map((s) => [s.label, s.value] as (string | number)[]),
              ["Registered (all)", reg.funnel.registered], ["Email verified", reg.funnel.emailVerified], ["Account created", reg.funnel.accountCreated]],
          } : undefined}
          summary={reg ? sliceSummary(reg.byStatus) : undefined}>
          {reg && <BarsH data={asRows(regRows)} config={single("value", "Registrations")} labelWidth={130}
            tones={regRows.map((s) => toneOf(s.key))} />}
        </ChartCard>
        <ChartCard metric="registrationsOverTime" icon={TrendingUp} state={cardState(state, !!reg && reg.perWeek.length === 0)}
          table={reg ? { columns: ["Week of", "Registrations"], rows: reg.perWeek.map((w) => [weekLabel(w.week), w.count]) } : undefined}>
          {reg && <AreaTrend data={reg.perWeek} xKey="week" yKey="count" formatX={weekLabel} config={single("count", "Registrations")} />}
        </ChartCard>
      </div>
    </>
  );
}

