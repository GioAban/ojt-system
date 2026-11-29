import {
  BadgeCheck, BarChart3, Building2, CalendarClock, ChartPie, ClipboardCheck, Clock, FileCheck2, GraduationCap, Grid3x3,
  Layers, Sparkles, Star, Table2, TrendingUp, UserPlus, Users,
} from "lucide-react";
import {
  STATUS_CONFIG, STATUS_KEYS, shortSemester, sliceConfig, stackRows, tone, total, weekLabel, type SectionState,
} from "@/lib/analytics";
import type {
  ActivityData, CompaniesData, EvaluationsData, HoursData, Overview, RequirementsData, Slice, Stack, TrendRow, TrendsData,
} from "@/types/analytics";
import { ChartCard, type TableData } from "@/components/analytics/ChartCard";
import { AreaTrend, DonutChart, HBarChart, Heatmap, RadarCriteria, StackedBarChart, VBarChart } from "@/components/analytics/charts";

/**
 * Mga bahagi ng chart na ginagamit ng Analytics (buod ng maraming semester) at ng Dashboard (gawain ngayong
 * semester). Iisang component bawat chart: walang kinopyang code sa pagitan ng dalawang page.
 */

// ---------------------------------------------------------------------------
// Maliliit na tulong para sa table at buod (screen reader)
// ---------------------------------------------------------------------------

function sliceTable(slices: Slice[], first: string, second = "Count"): TableData {
  return { columns: [first, second], rows: slices.map((s) => [s.label, s.value]) };
}

function sliceSummary(slices: Slice[]) {
  return slices.map((s) => `${s.label}: ${s.value}`).join(", ");
}

function stackTable(stacks: Stack[], first: string): TableData {
  return {
    columns: [first, ...STATUS_KEYS.map((k) => STATUS_CONFIG[k].label)],
    rows: stacks.map((s) => [s.label, ...STATUS_KEYS.map((k) => s.values[k] ?? 0)]),
  };
}

function stackEmpty(stacks: Stack[]) {
  return stacks.length === 0 || stacks.every((s) => Object.values(s.values).every((v) => !v));
}

const asBars = (slices: Slice[]) => slices.map((s) => ({ label: s.label, value: s.value }));

const COUNT_CONFIG = { value: { label: "Students", theme: tone(0) } };

/** Pamagat ng bawat bahagi ng page */
function SectionTitle({ title, note }: { title: string; note?: string }) {
  return (
    <div className="mb-3 mt-8 flex flex-wrap items-baseline gap-x-3 gap-y-1 border-b pb-2">
      <h2 className="text-base font-semibold">{title}</h2>
      {note && <p className="text-xs text-muted-foreground">{note}</p>}
    </div>
  );
}

const GRID = "grid gap-4 md:grid-cols-2 xl:grid-cols-3 2xl:grid-cols-4";

type State<T> = SectionState<T>;

const pctText = (v: number | null) => (v == null ? "–" : `${v}%`);
const numText = (v: number | null) => (v == null ? "–" : String(v));

// ===========================================================================
// ANALYTICS (buod)
// ===========================================================================

/** Trends kada semester: paghahambing ng mga semester sa saklaw */
export function TrendsSection({ state }: { state: State<TrendsData> }) {
  const d = state.data;
  const loading = state.loading && !d;
  const rows = d?.rows ?? [];
  const data = rows.map((r) => ({ ...r, label: r.semester })) as unknown as Record<string, string | number>[];
  const few = !!d && rows.length < 2;
  const common = { loading, error: state.error, onRetry: state.reload, empty: !!d && rows.length === 0 };
  const table = (cols: string[], pick: (r: TrendRow) => (string | number)[]): TableData | undefined =>
    d ? { columns: ["Semester", ...cols], rows: rows.map((r) => [r.semester, ...pick(r)]) } : undefined;
  return (
    <>
      <SectionTitle title="Trends by semester"
        note={few ? "Only one semester in this scope. Choose All time or a school year to compare semesters." : "Compare semesters side by side."} />
      <div className={GRID}>
        <ChartCard title="Students per semester" description="Student records in each semester." icon={Users} {...common}
          table={table(["Students"], (r) => [r.students])}>
          {d && <VBarChart data={data} xKey="label" series={["students"]} formatX={shortSemester}
            config={{ students: { label: "Students", theme: tone(0) } }} />}
        </ChartCard>
        <ChartCard title="Placement and completion" description="Share of students deployed or completed, and completed." icon={TrendingUp}
          {...common} table={table(["Placement %", "Completion %"], (r) => [pctText(r.placementPct), pctText(r.completionPct)])}>
          {d && <VBarChart data={data} xKey="label" series={["placementPct", "completionPct"]} formatX={shortSemester}
            config={{ placementPct: { label: "Placement %", theme: tone(0) }, completionPct: { label: "Completion %", theme: tone(1) } }} />}
        </ChartCard>
        <ChartCard title="Hours and requirements" description="Average hours progress and requirements done." icon={Clock}
          {...common} table={table(["Hours %", "Requirements done %"], (r) => [pctText(r.hoursAvgPct), pctText(r.reqDonePct)])}>
          {d && <VBarChart data={data} xKey="label" series={["hoursAvgPct", "reqDonePct"]} formatX={shortSemester}
            config={{ hoursAvgPct: { label: "Hours %", theme: tone(0) }, reqDonePct: { label: "Requirements done %", theme: tone(2) } }} />}
        </ChartCard>
        <ChartCard title="Evaluation averages" description="Average midterm and final score (out of 100)." icon={BarChart3}
          {...common} empty={!!d && rows.every((r) => r.midtermAvg == null && r.finalAvg == null)} table={table(["Midterm", "Final"], (r) => [numText(r.midtermAvg), numText(r.finalAvg)])}>
          {d && <VBarChart data={data} xKey="label" series={["midtermAvg", "finalAvg"]} formatX={shortSemester}
            config={{ midtermAvg: { label: "Midterm", theme: tone(1) }, finalAvg: { label: "Final", theme: tone(0) } }} />}
        </ChartCard>
        <ChartCard title="Companies and registrations" description="Companies with students, registrations and accounts created."
          icon={Building2} {...common}
          table={table(["Companies", "Registrations", "Accounts created"], (r) => [r.companies, r.registrations, r.accountsCreated])}>
          {d && <VBarChart data={data} xKey="label" series={["companies", "registrations", "accountsCreated"]} formatX={shortSemester}
            config={{
              companies: { label: "Companies", theme: tone(0) },
              registrations: { label: "Registrations", theme: tone(2) },
              accountsCreated: { label: "Accounts created", theme: tone(1) },
            }} />}
        </ChartCard>
      </div>
      <SemesterTable rows={rows} loading={loading} />
    </>
  );
}

/** Ang parehong bilang bilang table, isang row bawat semester (madaling ihambing) */
function SemesterTable({ rows, loading }: { rows: TrendRow[]; loading: boolean }) {
  if (loading || rows.length === 0) return null;
  const head = ["Semester", "Students", "Placed", "Completed", "Placement", "Completion", "Hours", "Req. done", "Midterm", "Final", "Companies", "Registrations"];
  return (
    <div className="mt-4 rounded-xl border bg-card">
      <div className="flex items-center gap-2 border-b px-4 py-3">
        <Table2 className="h-4 w-4 text-muted-foreground" aria-hidden />
        <h3 className="text-sm font-semibold">Semester comparison</h3>
      </div>
      <div className="overflow-x-auto">
        <table className="w-full min-w-[760px] text-sm">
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
                {[r.students, r.placed, r.completed, pctText(r.placementPct), pctText(r.completionPct), pctText(r.hoursAvgPct),
                  pctText(r.reqDonePct), numText(r.midtermAvg), numText(r.finalAvg), r.companies, r.registrations].map((v, i) => (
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

export function StudentsSection({ state }: { state: State<Overview> }) {
  const o = state.data;
  const loading = state.loading && !o;
  const common = { loading, error: state.error, onRetry: state.reload };
  return (
    <>
      <SectionTitle title="Students" />
      <div className={GRID}>
        <ChartCard title="Placement status" description="Where your students are in the OJT process." icon={ChartPie} {...common}
          empty={!!o && total(o.byStatus) === 0} table={o ? sliceTable(o.byStatus, "Status", "Students") : undefined}
          summary={o ? sliceSummary(o.byStatus) : undefined}>
          {o && <DonutChart data={o.byStatus} config={sliceConfig(o.byStatus)} centerLabel="Students" />}
        </ChartCard>
        <ChartCard title="Students by section" description="Number of students in each course / section." icon={Users} {...common}
          empty={!!o && o.bySection.length === 0} table={o ? sliceTable(o.bySection, "Section", "Students") : undefined}
          summary={o ? sliceSummary(o.bySection) : undefined}>
          {o && <HBarChart data={asBars(o.bySection)} config={COUNT_CONFIG} />}
        </ChartCard>
        <ChartCard title="Students by sex" description="Sex at birth, as recorded in the student profile." icon={Users} {...common}
          empty={!!o && o.bySex.length === 0} table={o ? sliceTable(o.bySex, "Sex", "Students") : undefined}
          summary={o ? sliceSummary(o.bySex) : undefined}>
          {o && <VBarChart data={asBars(o.bySex)} config={COUNT_CONFIG} xKey="label" series={["value"]} />}
        </ChartCard>
        <ChartCard title="Students by year level" description="Year level from the student profile." icon={GraduationCap} {...common}
          empty={!!o && o.byYear.length === 0} table={o ? sliceTable(o.byYear, "Year", "Students") : undefined}
          summary={o ? sliceSummary(o.byYear) : undefined}>
          {o && <VBarChart data={asBars(o.byYear)} config={COUNT_CONFIG} xKey="label" series={["value"]} />}
        </ChartCard>
        <ChartCard wide title="Placement status by section" description="How far each section is in the OJT process."
          icon={Layers} {...common} empty={!!o && o.statusBySection.length === 0}
          table={o ? {
            columns: ["Section", ...o.byStatus.map((s) => s.label)],
            rows: o.statusBySection.map((s) => [s.label, ...o.byStatus.map((b) => s.values[b.label] ?? 0)]),
          } : undefined}>
          {o && (
            <StackedBarChart
              data={o.statusBySection.map((s) => ({ label: s.label, ...Object.fromEntries(o.byStatus.map((b) => [b.key, s.values[b.label] ?? 0])) }))}
              config={sliceConfig(o.byStatus)} keys={o.byStatus.map((b) => b.key)} horizontal labelWidth={90} />
          )}
        </ChartCard>
      </div>
    </>
  );
}

const TIMING_CONFIG = {
  onTime: { label: "On time", theme: tone(0) },
  late: { label: "Late", theme: tone(1) },
  missing: { label: "Missing", theme: tone(3) },
  notYetDue: { label: "Not yet due", theme: tone(4) },
};
const TIMING_KEYS = ["onTime", "late", "missing", "notYetDue"];

/** On time vs late: parehong kahulugan at bilang ng "Submissions overview" ng Dashboard */
export function TimelinessSection({ state }: { state: State<RequirementsData> }) {
  const d = state.data;
  const loading = state.loading && !d;
  const t = d?.requirements;
  return (
    <>
      <SectionTitle title="Requirements" note="Pre- and post-deployment requirements, and evaluations." />
      <div className={GRID}>
        <ChartCard wide title="On time vs late" description="Turn-in timing for each requirement."
          icon={CalendarClock} loading={loading} error={state.error} onRetry={state.reload}
          empty={!!d && stackEmpty(d.timeliness)}
          note={
            <>
              Based on the last upload vs the due date, the same as the Dashboard. Items without a due date count as on time
              once turned in. Post-deployment items count only for deployed or completed students.
              {t ? ` In total: ${t.onTime} on time, ${t.late} late, ${t.missing} missing, ${t.notYetDue} not yet due.` : ""}
            </>
          }
          table={d ? {
            columns: ["Requirement", "On time", "Late", "Missing", "Not yet due"],
            rows: d.timeliness.map((r) => [r.label, r.values.onTime ?? 0, r.values.late ?? 0, r.values.missing ?? 0, r.values.notYetDue ?? 0]),
          } : undefined}>
          {d && <StackedBarChart data={stackRows(d.timeliness)} keys={TIMING_KEYS} horizontal labelWidth={130} config={TIMING_CONFIG} />}
        </ChartCard>
      </div>
    </>
  );
}

export function OutcomeHoursSection({ state }: { state: State<HoursData> }) {
  const d = state.data;
  const loading = state.loading && !d;
  const bucketConfig = d ? sliceConfig(d.progressBuckets) : {};
  const common = { loading, error: state.error, onRetry: state.reload };
  return (
    <>
      <SectionTitle title="Hours" />
      <div className={GRID}>
        <ChartCard title="Hours progress" description="Rendered hours as a share of each student's required hours."
          icon={Clock} {...common}
          empty={!!d && total(d.progressBuckets) === 0} table={d ? sliceTable(d.progressBuckets, "Progress", "Students") : undefined}
          summary={d ? sliceSummary(d.progressBuckets) : undefined}>
          {d && <VBarChart data={d.progressBuckets.map((b) => ({ label: b.label, value: b.value }))} config={{ ...bucketConfig, value: { label: "Students", theme: tone(0) } }} xKey="label" series={["value"]} formatX={(v) => (v === "No required hours" ? "None set" : v)} />}
        </ChartCard>
        <ChartCard title="Average hours by section" description="Average rendered vs required hours." icon={BarChart3}
          {...common} empty={!!d && d.bySection.length === 0}
          table={d ? { columns: ["Section", "Rendered", "Required"], rows: d.bySection.map((s) => [s.section, s.rendered, s.required]) } : undefined}>
          {d && (
            <VBarChart data={d.bySection.map((s) => ({ section: s.section, rendered: s.rendered, required: s.required }))}
              xKey="section" series={["rendered", "required"]}
              config={{ rendered: { label: "Rendered", theme: tone(0) }, required: { label: "Required", theme: tone(4) } }} />
          )}
        </ChartCard>
        {(loading || (d && d.ratings.length > 0)) && (
          <ChartCard title="Supervisor ratings" description="Ratings given by supervisors on weekly reports (1 to 5)."
            icon={Star} {...common}
            table={d ? sliceTable(d.ratings, "Rating", "Reports") : undefined} summary={d ? sliceSummary(d.ratings) : undefined}>
            {d && <VBarChart data={asBars(d.ratings)} config={{ value: { label: "Reports", theme: tone(0) } }} xKey="label" series={["value"]} />}
          </ChartCard>
        )}
      </div>
    </>
  );
}

export function EvaluationScoresSection({ state }: { state: State<EvaluationsData> }) {
  const d = state.data;
  const loading = state.loading && !d;
  const common = { loading, error: state.error, onRetry: state.reload };
  return (
    <>
      <SectionTitle title="Evaluations" />
      <div className={GRID}>
        <ChartCard title="Midterm vs final scores" description="Number of students per score range (out of 100)."
          icon={BarChart3} {...common} empty={!!d && d.scoreBuckets.every((b) => b.midterm + b.fin === 0)}
          table={d ? { columns: ["Score", "Midterm", "Final"], rows: d.scoreBuckets.map((b) => [b.bucket, b.midterm, b.fin]) } : undefined}>
          {d && (
            <VBarChart data={d.scoreBuckets} xKey="bucket" series={["midterm", "fin"]}
              config={{ midterm: { label: "Midterm", theme: tone(1) }, fin: { label: "Final", theme: tone(0) } }} />
          )}
        </ChartCard>
        <ChartCard title="Midterm: average per criterion" description="Average rating as a share of the highest rating."
          icon={Sparkles} {...common} empty={!!d && d.criteriaMidterm.length === 0}
          table={d ? { columns: ["Criterion", "Average %"], rows: d.criteriaMidterm.map((c) => [c.name, c.pct]) } : undefined}>
          {d && <RadarCriteria data={d.criteriaMidterm} config={{ pct: { label: "Average %", theme: tone(0) } }} />}
        </ChartCard>
        <ChartCard title="Final: average per criterion" description="Average grade as a share of the highest grade."
          icon={Sparkles} {...common} empty={!!d && d.criteriaFinal.length === 0}
          table={d ? { columns: ["Criterion", "Average %"], rows: d.criteriaFinal.map((c) => [c.name, c.pct]) } : undefined}>
          {d && (
            <HBarChart data={d.criteriaFinal.map((c) => ({ label: c.name, pct: c.pct }))} valueKey="pct" labelWidth={140}
              config={{ pct: { label: "Average %", theme: tone(0) } }} />
          )}
        </ChartCard>
      </div>
    </>
  );
}

export function CompaniesSkillsSection({ state }: { state: State<CompaniesData> }) {
  const d = state.data;
  const loading = state.loading && !d;
  const common = { loading, error: state.error, onRetry: state.reload };
  return (
    <>
      <SectionTitle title="Companies and skills" />
      <div className={GRID}>
        <ChartCard wide title="Students per company" description="Top 10 host training establishments by number of students."
          icon={Building2} {...common} empty={!!d && d.perCompany.length === 0}
          note={d ? `Based on each student's current company. A company in several semesters counts once.${d.noCompany > 0 ? ` ${d.noCompany} student${d.noCompany === 1 ? " has" : "s have"} no company yet.` : ""}` : undefined}
          table={d ? sliceTable(d.perCompany, "Company", "Students") : undefined}>
          {d && <HBarChart data={asBars(d.perCompany)} config={COUNT_CONFIG} labelWidth={150} />}
        </ChartCard>
        <ChartCard title="Companies by nature" description="Your approved companies (each company counted once)." icon={Building2}
          {...common} empty={!!d && d.byNature.length === 0} table={d ? sliceTable(d.byNature, "Nature", "Companies") : undefined}>
          {d && <HBarChart data={asBars(d.byNature)} config={{ value: { label: "Companies", theme: tone(0) } }} />}
        </ChartCard>
        {(loading || (d && d.skills.length > 0)) && (
          <ChartCard title="Top skills" description="Skills your students listed most often." icon={Sparkles} {...common}
            table={d ? sliceTable(d.skills, "Skill", "Students") : undefined}>
            {d && <HBarChart data={asBars(d.skills)} config={COUNT_CONFIG} />}
          </ChartCard>
        )}
        {d && d.prediction.length > 0 && (
          <ChartCard title="Predicted employability" description="From the employability prediction, where available."
            icon={TrendingUp} loading={false} table={sliceTable(d.prediction, "Level", "Students")} summary={sliceSummary(d.prediction)}>
            <DonutChart data={d.prediction} config={sliceConfig(d.prediction)} centerLabel="Students" />
          </ChartCard>
        )}
      </div>
    </>
  );
}

// ===========================================================================
// DASHBOARD (gawain ngayong semester)
// ===========================================================================

/** Lahat ng chart ng "Activity this semester" sa Dashboard (isang request: /analytics/activity) */
export function ActivitySections({ state }: { state: State<ActivityData> }) {
  const d = state.data;
  const loading = state.loading && !d;
  const common = { loading, error: state.error, onRetry: state.reload };
  const reg = d?.registrations;
  const funnel = reg ? [
    { label: "Registered", value: reg.funnel.registered },
    { label: d?.manualVerification ? "Verified" : "Email verified", value: reg.funnel.emailVerified },
    { label: "Account created", value: reg.funnel.accountCreated },
  ] : [];
  return (
    <>
      <SectionTitle title="Requirements this semester" />
      <div className={GRID}>
        <ChartCard wide title="Status per requirement" description="Checked, waiting, needing revision, or not submitted yet."
          icon={FileCheck2} {...common} empty={!!d && stackEmpty(d.perRequirement)}
          table={d ? stackTable(d.perRequirement, "Requirement") : undefined}>
          {d && <StackedBarChart data={stackRows(d.perRequirement)} config={STATUS_CONFIG} keys={STATUS_KEYS} horizontal labelWidth={130} />}
        </ChartCard>
        <ChartCard wide title="Uploads by week" description="Files uploaded by your students each week, by kind of work."
          icon={Grid3x3} {...common} empty={!!d && d.heatmap.weeks.length === 0}
          table={d ? {
            columns: ["Week of", ...d.heatmap.rows],
            rows: d.heatmap.weeks.map((w, i) => [weekLabel(w), ...d.heatmap.rows.map((_, r) => d.heatmap.cells[r]?.[i] ?? 0)]),
          } : undefined}>
          {d && <Heatmap rows={d.heatmap.rows} columns={d.heatmap.weeks} cells={d.heatmap.cells} formatColumn={weekLabel} />}
        </ChartCard>
      </div>

      <SectionTitle title="DTR and weekly reports" note="Missing counts only students who are deployed or completed." />
      <div className={GRID}>
        <ChartCard title="Hours rendered per month" description="Total hours from DTRs you have checked." icon={TrendingUp}
          {...common} empty={!!d && d.perMonth.every((m) => m.hours === 0)}
          table={d ? { columns: ["Month", "Hours"], rows: d.perMonth.map((m) => [m.month, m.hours]) } : undefined}>
          {d && <AreaTrend data={d.perMonth} xKey="month" yKey="hours" config={{ hours: { label: "Hours", theme: tone(0) } }} />}
        </ChartCard>
        <ChartCard title="DTR status per month" description="Monthly DTRs of deployed students." icon={ClipboardCheck}
          {...common} empty={!!d && stackEmpty(d.dtrStatus)} table={d ? stackTable(d.dtrStatus, "Month") : undefined}>
          {d && <StackedBarChart data={stackRows(d.dtrStatus)} config={STATUS_CONFIG} keys={STATUS_KEYS} />}
        </ChartCard>
        <ChartCard wide title="Weekly reports per week" description="Weekly reports of deployed students, week by week."
          icon={Layers} {...common} empty={!!d && stackEmpty(d.weekly)}
          table={d ? stackTable(d.weekly.map((w) => ({ ...w, label: weekLabel(w.label) })), "Week of") : undefined}>
          {d && <StackedBarChart data={stackRows(d.weekly)} config={STATUS_CONFIG} keys={STATUS_KEYS} formatX={weekLabel} />}
        </ChartCard>
        <ChartCard title="Weekly report status" description="All weekly reports this semester." icon={ChartPie}
          {...common} empty={!!d && total(d.weeklyOverall) === 0}
          table={d ? sliceTable(d.weeklyOverall, "Status", "Reports") : undefined} summary={d ? sliceSummary(d.weeklyOverall) : undefined}>
          {d && <DonutChart data={d.weeklyOverall} config={STATUS_CONFIG} centerLabel="Expected" />}
        </ChartCard>
        <ChartCard title="Evaluation status" description="Midterm and final evaluations of deployed students."
          icon={BadgeCheck} {...common} empty={!!d && stackEmpty(d.evaluationStatus)}
          table={d ? stackTable(d.evaluationStatus, "Evaluation") : undefined}>
          {d && <StackedBarChart data={stackRows(d.evaluationStatus)} config={STATUS_CONFIG} keys={STATUS_KEYS} />}
        </ChartCard>
      </div>

      <SectionTitle title="Companies and registrations this semester" />
      <div className={GRID}>
        <ChartCard title="Company requests" description="Requests from students to add a company." icon={ChartPie}
          {...common} empty={!!d && total(d.requests) === 0}
          note={d ? `Accepting new requests: ${d.accepting ? "Yes" : "No"}.` : undefined}
          table={d ? sliceTable(d.requests, "Status", "Requests") : undefined} summary={d ? sliceSummary(d.requests) : undefined}>
          {d && <DonutChart data={d.requests} config={sliceConfig(d.requests)} centerLabel="Requests" />}
        </ChartCard>
        <ChartCard title="Applications" description="Student applications to company departments." icon={ChartPie}
          {...common} empty={!!d && total(d.applications) === 0}
          table={d ? sliceTable(d.applications, "Status", "Applications") : undefined} summary={d ? sliceSummary(d.applications) : undefined}>
          {d && <DonutChart data={d.applications} config={sliceConfig(d.applications)} centerLabel="Applications" />}
        </ChartCard>
        <ChartCard title="Registrations by status" description="Everyone who used your registration link this semester."
          icon={UserPlus} {...common} empty={!!reg && total(reg.byStatus) === 0}
          table={reg ? sliceTable(reg.byStatus, "Status", "Registrations") : undefined} summary={reg ? sliceSummary(reg.byStatus) : undefined}>
          {reg && <DonutChart data={reg.byStatus} config={sliceConfig(reg.byStatus)} centerLabel="Registrations" half />}
        </ChartCard>
        <ChartCard title="Registrations over time" description="New registrations per week." icon={TrendingUp}
          {...common} empty={!!reg && reg.perWeek.length === 0}
          table={reg ? { columns: ["Week of", "Registrations"], rows: reg.perWeek.map((w) => [weekLabel(w.week), w.count]) } : undefined}>
          {reg && <AreaTrend data={reg.perWeek} xKey="week" yKey="count" formatX={weekLabel} config={{ count: { label: "Registrations", theme: tone(0) } }} />}
        </ChartCard>
        <ChartCard title="Verification funnel" description="From registering to having an account." icon={BadgeCheck}
          {...common} empty={!!reg && reg.funnel.registered === 0}
          note={reg ? `${reg.funnel.manual} verified by you.${d?.manualVerification ? "" : " Unverified registrations are removed after 7 days."}` : undefined}
          table={reg ? { columns: ["Step", "Registrations"], rows: funnel.map((f) => [f.label, f.value]) } : undefined}
          summary={funnel.map((f) => `${f.label}: ${f.value}`).join(", ")}>
          {reg && <HBarChart data={funnel} config={{ value: { label: "Registrations", theme: tone(0) } }} labelWidth={120} />}
        </ChartCard>
      </div>
    </>
  );
}
