import { useCallback, useEffect, useState } from "react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { CACHED_AT_HEADER } from "@/offline/readCache";
import type { ChartConfig } from "@/components/ui/chart";
import type { ScopeKind } from "@/types/analytics";

export const ANALYTICS = "/coordinator/analytics";

/** Saklaw at filter ng isang request. semesterId ay para sa scope=semester (at sa Dashboard). */
export interface AnalyticsParams {
  scope: ScopeKind;
  schoolYear: string | null;
  semesterId: number | null;
  section: string | null;
  companyId: number | null;
}

export interface SectionState<T> {
  data: T | null;
  error: string;
  loading: boolean;
  /** Galing sa naka-save sa device (offline): kailan ito nakuha */
  cachedAt: number | null;
  reload: () => void;
}

/** Ang query params ng request (walang laman = hindi ipinapadala) */
export function queryParams(p: AnalyticsParams, withFilters = true) {
  return {
    scope: p.scope,
    schoolYear: p.scope === "year" ? p.schoolYear ?? undefined : undefined,
    semesterId: p.semesterId ?? undefined,
    section: withFilters ? p.section ?? undefined : undefined,
    companyId: withFilters ? p.companyId ?? undefined : undefined,
  };
}

/**
 * Isang bahagi ng Analytics (o ng Dashboard): sariling request, sariling loading/error, kaya ang mabagal o pumalyang
 * bahagi ay hindi humaharang sa iba. version = pindot ng Refresh (kinukuha ulit kahit pareho ang filter).
 */
export function useAnalyticsSection<T>(
  path: string,
  params: AnalyticsParams | null,
  version: number,
  withFilters = true,
): SectionState<T> {
  const [retry, setRetry] = useState(0);
  const [state, setState] = useState<{ forKey: string; data: T | null; error: string; cachedAt: number | null }>({
    forKey: "", data: null, error: "", cachedAt: null,
  });
  const query = params ? queryParams(params, withFilters) : null;
  const queryKey = query ? JSON.stringify(query) : null;
  // Ang request na dapat makita ngayon; habang hindi pa ito ang nasa state, "loading"
  const key = `${path}|${queryKey}|${version}|${retry}`;

  useEffect(() => {
    if (queryKey === null) return;
    let cancelled = false;
    api
      .get<T>(`${ANALYTICS}/${path}`, { params: JSON.parse(queryKey) as Record<string, unknown> })
      .then((res) => {
        if (cancelled) return;
        const cached = Number(res.headers?.[CACHED_AT_HEADER]);
        setState({ forKey: key, data: res.data, error: "", cachedAt: Number.isFinite(cached) && cached > 0 ? cached : null });
      })
      .catch((err) => {
        if (cancelled) return;
        setState((s) => ({ ...s, forKey: key, error: getErrorMessage(err, "Couldn't load this section.") }));
      });
    return () => {
      cancelled = true;
    };
  }, [key, path, queryKey]);

  const reload = useCallback(() => setRetry((n) => n + 1), []);
  const loading = queryKey !== null && state.forKey !== key;
  return { data: state.data, error: loading ? "" : state.error, loading, cachedAt: state.cachedAt, reload };
}

// ---------------------------------------------------------------------------
// Huling saklaw at filter (kada user), sa localStorage
// ---------------------------------------------------------------------------

function storeKey(name: string) {
  try {
    return `${name}:${(localStorage.getItem("email") ?? "").toLowerCase()}`;
  } catch {
    return `${name}:`;
  }
}

export interface ScopeChoice {
  scope: ScopeKind;
  schoolYear: string | null;
  semesterId: number | null;
}

/** "all", "year:2025-2026", "semester:12" (value ng Select at key ng filter) */
export function scopeValue(c: ScopeChoice) {
  if (c.scope === "year") return `year:${c.schoolYear ?? ""}`;
  if (c.scope === "semester") return `semester:${c.semesterId ?? ""}`;
  return "all";
}

export function parseScope(value: string): ScopeChoice {
  if (value.startsWith("year:")) return { scope: "year", schoolYear: value.slice(5), semesterId: null };
  if (value.startsWith("semester:")) {
    const id = Number(value.slice(9));
    if (Number.isFinite(id) && id > 0) return { scope: "semester", schoolYear: null, semesterId: id };
  }
  return { scope: "all", schoolYear: null, semesterId: null };
}

/** All time ang default */
export function loadScope(): ScopeChoice {
  try {
    return parseScope(localStorage.getItem(storeKey("analytics_scope")) ?? "all");
  } catch {
    return parseScope("all");
  }
}

export function saveScope(c: ScopeChoice) {
  try {
    localStorage.setItem(storeKey("analytics_scope"), scopeValue(c));
  } catch {
    // walang storage: sa session na ito lang
  }
}

export function loadFilters(scopeKey: string): { section: string | null; companyId: number | null } {
  try {
    const all = JSON.parse(localStorage.getItem(storeKey("analytics_filters")) ?? "{}") as Record<string, { section?: string | null; companyId?: number | null }>;
    const f = all[scopeKey] ?? {};
    return { section: f.section ?? null, companyId: typeof f.companyId === "number" ? f.companyId : null };
  } catch {
    return { section: null, companyId: null };
  }
}

export function saveFilters(scopeKey: string, section: string | null, companyId: number | null) {
  try {
    const all = JSON.parse(localStorage.getItem(storeKey("analytics_filters")) ?? "{}") as Record<string, unknown>;
    all[scopeKey] = { section, companyId };
    localStorage.setItem(storeKey("analytics_filters"), JSON.stringify(all));
  } catch {
    // walang storage: sa session na ito lang
  }
}

/** "First Semester, 2025-2026" -> "1st Sem 25–26" (para sa maikling axis) */
export function shortSemester(name: string) {
  let v = name
    .replace(/first\s+semester/i, "1st Sem")
    .replace(/second\s+semester/i, "2nd Sem")
    .replace(/summer(\s+term)?/i, "Summer");
  v = v.replace(/(\d{2})(\d{2})\s*[-–]\s*(\d{2})(\d{2})/, "$2–$4").replace(/,\s*/, " ");
  return v.length > 18 ? `${v.slice(0, 17)}…` : v;
}

// ---------------------------------------------------------------------------
// Kulay: mga chart token lang (--chart-1..5). Sa light, pinakamadilim muna; sa dark, pinakamaliwanag muna,
// para laging may contrast sa card.
// ---------------------------------------------------------------------------

const LIGHT = [5, 2, 4, 3, 1];
const DARK = [1, 2, 3, 4, 5];

export function tone(i: number) {
  const n = ((i % 5) + 5) % 5;
  return { light: `var(--chart-${LIGHT[n]})`, dark: `var(--chart-${DARK[n]})` };
}

/** Config para sa mga Slice (donut/bar): bawat key ay may label at kulay */
export function sliceConfig(slices: { key: string; label: string }[]): ChartConfig {
  const config: ChartConfig = { value: { label: "Count" } };
  slices.forEach((s, i) => {
    config[s.key] = { label: s.label, theme: tone(i) };
  });
  return config;
}

/** Mga status ng isinumite (pare-pareho sa lahat ng chart) */
export const STATUS_CONFIG = {
  checked: { label: "Checked", theme: { light: "var(--chart-5)", dark: "var(--chart-1)" } },
  forChecking: { label: "For checking", theme: { light: "var(--chart-2)", dark: "var(--chart-2)" } },
  invalid: { label: "Needs revision", theme: { light: "var(--chart-4)", dark: "var(--chart-3)" } },
  missing: { label: "Not submitted", theme: { light: "var(--chart-1)", dark: "var(--chart-4)" } },
} satisfies ChartConfig;

export const STATUS_KEYS = ["checked", "forChecking", "invalid", "missing"] as const;

/** Stack[] -> mga row para sa Recharts ({label, checked, ...}) */
export function stackRows(stacks: { label: string; values: Record<string, number> }[]) {
  return stacks.map((s) => ({ label: s.label, ...s.values }));
}

export function total(values: { value: number }[]) {
  return values.reduce((sum, v) => sum + v.value, 0);
}

/** "2026-11-23" -> "Nov 23" */
export function weekLabel(iso: string) {
  const d = new Date(`${iso}T00:00:00`);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleDateString(undefined, { month: "short", day: "numeric" });
}

export function pct(part: number, whole: number) {
  return whole > 0 ? Math.round((part / whole) * 100) : 0;
}
