import { useState } from "react";
import { Download, Loader2, RotateCw, WifiOff } from "lucide-react";
import { DashboardLayout } from "@/components/DashboardLayout";
import { useOnRefresh } from "@/lib/refresh";
import { downloadFile } from "@/lib/download";
import { notify } from "@/lib/notify";
import { useConnection } from "@/offline/connection";
import {
  ANALYTICS, loadFilters, loadScope, parseScope, pct, queryParams, saveFilters, saveScope, scopeValue, useAnalyticsSection,
  type AnalyticsFilterChoice, type AnalyticsParams, type ScopeChoice,
} from "@/lib/analytics";
import type {
  AnalyticsFilters, CompaniesData, EvaluationsData, HoursData, Overview, RequirementsData, Scopes, TrendsData,
} from "@/types/analytics";
import { KpiCard } from "@/components/charts/ChartCard";
import {
  CompaniesSkillsSection, EvaluationScoresSection, OutcomeHoursSection, StudentsSection, TimelinessSection, TrendsSection,
} from "@/components/analytics/sections";
import { Button } from "@/components/ui/button";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";

/**
 * Analytics ng coordinator: ang pinakamalaking buod, sa lahat ng semester (All time, ang default), isang school year,
 * o isang semester. Hindi ito sumusunod sa semester picker sa itaas; ang gawain ngayong semester ay nasa Dashboard.
 * Bawat bahagi ay may sariling request, kaya hindi nadadamay ang iba kapag may mabagal o pumalya.
 */
export default function AnalyticsPage() {
  const [choice, setChoice] = useState<ScopeChoice>(loadScope);
  const scopeKey = scopeValue(choice);
  const [filters, setFilters] = useState(() => loadFilters(scopeKey));
  const [shownKey, setShownKey] = useState(scopeKey);
  if (scopeKey !== shownKey) {
    // Bagong saklaw: ibalik ang huling filter na ginamit doon
    setShownKey(scopeKey);
    setFilters(loadFilters(scopeKey));
  }
  const [version, setVersion] = useState(0);
  const [downloading, setDownloading] = useState(false);
  const { online } = useConnection();
  useOnRefresh(() => setVersion((v) => v + 1));

  const params: AnalyticsParams = { ...choice, ...filters };
  const scopes = useAnalyticsSection<Scopes>("scopes", params, version, false);
  const options = useAnalyticsSection<AnalyticsFilters>("filters", params, version, false);
  const overview = useAnalyticsSection<Overview>("overview", params, version);
  const trends = useAnalyticsSection<TrendsData>("trends", params, version);
  const requirements = useAnalyticsSection<RequirementsData>("requirements", params, version);
  const hours = useAnalyticsSection<HoursData>("hours", params, version);
  const evaluations = useAnalyticsSection<EvaluationsData>("evaluations", params, version);
  const companies = useAnalyticsSection<CompaniesData>("companies", params, version);

  const sections = [overview, trends, requirements, hours, evaluations, companies];
  const cachedAt = Math.max(0, ...sections.map((s) => s.cachedAt ?? 0));
  const busy = sections.some((s) => s.loading);

  function changeScope(value: string) {
    const next = parseScope(value);
    setChoice(next);
    saveScope(next);
  }

  function change(next: AnalyticsFilterChoice) {
    setFilters(next);
    saveFilters(scopeKey, next);
  }

  async function download() {
    setDownloading(true);
    try {
      await downloadFile(`${ANALYTICS}/export.xlsx`, queryParams(params), "analytics.xlsx");
      notify.success("The Excel file was downloaded.");
    } catch (err) {
      notify.error(err instanceof Error ? err.message : "Couldn't download the Excel file.");
    } finally {
      setDownloading(false);
    }
  }

  const o = overview.data;
  const k = o?.kpis;
  const sc = scopes.data;
  const scopeLabel = o?.scope.label ?? (choice.scope === "all" ? "All time" : "");
  const offlineData = cachedAt > 0 || !online;

  return (
    <DashboardLayout wide>
      <div className="flex flex-col gap-3 lg:flex-row lg:items-end lg:justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight">Analytics</h1>
          <p className="text-sm text-muted-foreground">
            Summary of {scopeLabel || "your data"}
            {k ? ` · ${k.semesters} semester${k.semesters === 1 ? "" : "s"}` : ""} · your students only · not affected by the semester picker
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <NativeSelect aria-label="Scope" className="min-w-44 max-w-72" value={scopeKey} onChange={(e) => changeScope(e.target.value)}>
            <NativeSelectOption value="all">All time</NativeSelectOption>
            {sc && sc.schoolYears.length > 0 && (
              <optgroup label="School years">
                {sc.schoolYears.map((y) => (
                  <NativeSelectOption key={y.key} value={`year:${y.key}`}>
                    {y.label} · {y.semesterIds.length} semester{y.semesterIds.length === 1 ? "" : "s"}
                  </NativeSelectOption>
                ))}
              </optgroup>
            )}
            {sc && sc.semesters.length > 0 && (
              <optgroup label="Semesters">
                {sc.semesters.map((s) => <NativeSelectOption key={s.id} value={`semester:${s.id}`}>{s.name}</NativeSelectOption>)}
              </optgroup>
            )}
            {/* Ang naka-save na pinili na wala na sa listahan (hal. bago pa dumating ang listahan) */}
            {scopeKey !== "all" && sc && !sc.schoolYears.some((y) => `year:${y.key}` === scopeKey)
              && !sc.semesters.some((s) => `semester:${s.id}` === scopeKey) && (
              <NativeSelectOption value={scopeKey}>{scopeLabel || "Selected scope"}</NativeSelectOption>
            )}
          </NativeSelect>
          <NativeSelect aria-label="Course code" className="min-w-36" value={filters.section ?? ""}
            onChange={(e) => change({ ...filters, section: e.target.value || null })}>
            <NativeSelectOption value="">All course codes</NativeSelectOption>
            {(options.data?.sections ?? []).map((s) => <NativeSelectOption key={s} value={s}>{s}</NativeSelectOption>)}
            {filters.section && !options.data?.sections.includes(filters.section) && (
              <NativeSelectOption value={filters.section}>{filters.section}</NativeSelectOption>
            )}
          </NativeSelect>
          {((options.data?.subjectCodes ?? []).length > 0 || filters.subjectCode) && (
            <NativeSelect aria-label="Subject code" className="min-w-36" value={filters.subjectCode ?? ""}
              onChange={(e) => change({ ...filters, subjectCode: e.target.value || null })}>
              <NativeSelectOption value="">All subject codes</NativeSelectOption>
              {(options.data?.subjectCodes ?? []).map((b) => <NativeSelectOption key={b} value={b}>{b}</NativeSelectOption>)}
              {filters.subjectCode && !(options.data?.subjectCodes ?? []).includes(filters.subjectCode) && (
                <NativeSelectOption value={filters.subjectCode}>{filters.subjectCode}</NativeSelectOption>
              )}
            </NativeSelect>
          )}
          <NativeSelect aria-label="Company" className="min-w-44 max-w-64" value={filters.companyId ?? ""}
            onChange={(e) => change({ ...filters, companyId: e.target.value ? Number(e.target.value) : null })}>
            <NativeSelectOption value="">All companies</NativeSelectOption>
            {(options.data?.companies ?? []).map((c) => (
              <NativeSelectOption key={c.id} value={c.id}>{c.name}</NativeSelectOption>
            ))}
          </NativeSelect>
          <Button type="button" variant="outline" size="sm" disabled={busy} onClick={() => setVersion((v) => v + 1)}>
            <RotateCw className={busy ? "h-4 w-4 animate-spin" : "h-4 w-4"} /> Refresh
          </Button>
          <Button type="button" size="sm" disabled={offlineData || downloading} onClick={() => void download()}
            title={offlineData ? "Connect to the internet to download." : "Raw data for this scope and filters"}>
            {downloading ? <Loader2 className="h-4 w-4 animate-spin" /> : <Download className="h-4 w-4" />}
            {downloading ? "Preparing..." : "Download Excel"}
          </Button>
        </div>
      </div>

      {offlineData && (
        <p className="mt-3 flex items-center gap-2 rounded-lg border bg-muted/50 px-3 py-2 text-sm text-muted-foreground">
          <WifiOff className="h-4 w-4 shrink-0" />
          {cachedAt > 0 ? `Offline, showing saved data from ${new Date(cachedAt).toLocaleString()}.` : "You're offline."}{" "}
          Connect to the internet to download.
        </p>
      )}

      {/* KPI: bawat numero ay may "!" galing sa lib/metrics/definitions */}
      <div className="mt-5 grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-5">
        <KpiCard metric="kpiStudents" loading={overview.loading && !o} value={k ? String(k.students) : "–"}
          delta={k?.previousStudents != null ? k.students - k.previousStudents : null}
          detail={k ? (k.uniqueStudents !== k.students ? `${k.uniqueStudents} unique Student IDs` : `In ${k.sections} subject code${k.sections === 1 ? "" : "s"}`) : undefined} />
        <KpiCard metric="kpiPlacementRate" loading={overview.loading && !o} value={k ? `${pct(k.placed, k.approvedOrHigher)}%` : "–"}
          detail={k ? `${k.placed} of ${k.approvedOrHigher} approved or higher` : undefined} />
        <KpiCard metric="kpiCompletionRate" loading={overview.loading && !o} value={k ? `${pct(k.completed, k.students)}%` : "–"}
          detail={k ? `${k.completed} of ${k.students} completed` : undefined} />
        <KpiCard metric="kpiHoursProgress" loading={overview.loading && !o}
          value={k?.hoursAvgPct != null ? `${Math.round(k.hoursAvgPct)}%` : "–"}
          detail={k ? (k.noRequiredHours > 0 ? `${k.noRequiredHours} without required hours` : `Based on ${k.hoursBase} students`) : undefined} />
        <KpiCard metric="kpiRequirementsDone" loading={overview.loading && !o} value={k ? `${pct(k.reqChecked, k.reqExpected)}%` : "–"}
          detail={k ? `${k.reqChecked} of ${k.reqExpected} checked` : undefined} />
      </div>
      {overview.error && !o && (
        <p className="mt-2 text-sm text-muted-foreground">
          Couldn't load the summary. <button type="button" className="underline" onClick={overview.reload}>Retry</button>
        </p>
      )}
      <p className="mt-3 text-xs text-muted-foreground">
        Day-to-day work for the current semester (status per requirement, DTR, weekly reports, account status) is on the Dashboard.
      </p>

      <TrendsSection state={trends} />
      <StudentsSection state={overview} />
      <TimelinessSection state={requirements} />
      <OutcomeHoursSection state={hours} />
      <EvaluationScoresSection state={evaluations} />
      <CompaniesSkillsSection state={companies} />
    </DashboardLayout>
  );
}
