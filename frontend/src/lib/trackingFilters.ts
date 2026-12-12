/**
 * Mga filter ng Tracking (lahat ng view: Requirements ng Initial/Pre/Post, Weekly reports, DTR, evaluation).
 * Pang-view lang: walang binabago sa datos. Ang mga pagpipilian ay galing sa mga student ng semester.
 *
 * - Status: Assigned / For checking / Checked / Invalid ng requirement, linggo o buwan na pinili ("Any" =
 *   kahit isa). Ang N/A (hindi para sa student) ay hindi kailanman tumutugma.
 * - Company: `companyName` (galing sa department ng student; isa lang). Walang company = walang department.
 * - Course: `subjectCode` (ang Course code; luma ang pangalan ng column).
 * - Subject code at Sex at birth: gaya ng sa lib/studentFilters.
 */
import {
  NONE,
  NO_FILTERS,
  buildStudentFilterOptions,
  matchesStudentFilters,
  subjectKey,
  type FilterOption,
  type FilterableStudent,
  type StudentFilterOptions,
  type StudentFilterValue,
} from "@/lib/studentFilters";
import type { TrackingStatus } from "@/types/tracking";

export interface TrackingFilterValue extends StudentFilterValue {
  /** "" = lahat ng status */
  status: "" | TrackingStatus;
  /** Aling requirement / linggo / buwan para sa Status: "" = kahit alin, o ang ID nito */
  scope: string;
  /** "" = lahat; NONE = walang company; iba = pangalan ng company (key) */
  company: string;
  /** "" = lahat; NONE = walang course; iba = course (key) */
  course: string;
}

export const NO_TRACKING_FILTERS: TrackingFilterValue = { ...NO_FILTERS, status: "", scope: "", company: "", course: "" };

export const NO_COMPANY_LABEL = "No company / no agency";

/** Ang mga status, sa ayos ng legend ng Tracking */
export const STATUS_FILTER_OPTIONS: { value: "" | TrackingStatus; label: string }[] = [
  { value: "", label: "All statuses" },
  { value: "ASSIGNED", label: "Assigned" },
  { value: "FOR_CHECKING", label: "For checking" },
  { value: "CHECKED", label: "Checked" },
  { value: "INVALID", label: "Invalid" },
];

/** Key ng company: walang espasyo sa gilid at iisang espasyo sa loob; null kapag wala */
export function companyKey(name: string | null | undefined): string | null {
  const v = (name ?? "").trim().replace(/\s+/g, " ");
  return v ? v : null;
}

/** Key ng Course: gaya ng Subject code (malaking titik, walang espasyo sa gilid) */
export const courseKey = subjectKey;

const byName = (a: string, b: string) => a.localeCompare(b, undefined, { numeric: true, sensitivity: "base" });

/** Company: "All companies", saka "No company / no agency", saka ang mga company (A–Z) */
export function buildCompanyOptions(names: readonly (string | null | undefined)[], selected = ""): FilterOption[] {
  const values = [...new Set(names.map(companyKey).filter((k): k is string => k !== null))].sort(byName);
  if (selected && selected !== NONE && !values.includes(selected)) values.push(selected);
  return [
    { value: "", label: "All companies" },
    { value: NONE, label: NO_COMPANY_LABEL },
    ...values.map((v) => ({ value: v, label: v })),
  ];
}

/** Course: "All courses", ang mga course (A–Z), "No course" sa dulo kung may blangko */
export function buildCourseOptions(courses: readonly (string | null | undefined)[], selected = ""): FilterOption[] {
  const keys = courses.map(courseKey);
  const values = [...new Set(keys.filter((k): k is string => k !== null))].sort(byName);
  if (selected && selected !== NONE && !values.includes(selected)) values.push(selected);
  const out: FilterOption[] = [{ value: "", label: "All courses" }, ...values.map((v) => ({ value: v, label: v }))];
  if (keys.some((k) => k === null) || selected === NONE) out.push({ value: NONE, label: "No course" });
  return out;
}

export interface TrackingFilterOptions extends StudentFilterOptions {
  company: FilterOption[];
  course: FilterOption[];
}

export interface TrackingFilterSource extends FilterableStudent {
  subjectCode?: string | null;
  companyName?: string | null;
}

export function buildTrackingFilterOptions(
  students: readonly TrackingFilterSource[],
  selected: TrackingFilterValue = NO_TRACKING_FILTERS,
): TrackingFilterOptions {
  return {
    ...buildStudentFilterOptions(students, selected),
    company: buildCompanyOptions(students.map((s) => s.companyName), selected.company),
    course: buildCourseOptions(students.map((s) => s.subjectCode), selected.course),
  };
}

function matchKey(key: string | null, wanted: string) {
  if (!wanted) return true;
  if (wanted === NONE) return key === null;
  return key === wanted;
}

/** Paano makukuha ang status ng isang row: `statusOf(id)` = status, o null kapag N/A */
export interface StatusSource {
  /** Lahat ng requirement / linggo / buwan ng view (para sa "Any") */
  ids: readonly string[];
  statusOf: (id: string) => TrackingStatus | null;
}

/** Tumutugma ba ang status (kahit isa sa "Any", o ang napili lang) */
export function matchesStatus(source: StatusSource | null, f: Pick<TrackingFilterValue, "status" | "scope">): boolean {
  if (!f.status) return true;
  if (!source) return false;
  const ids = f.scope ? [f.scope] : source.ids;
  return ids.some((id) => source.statusOf(id) === f.status);
}

export interface TrackingRowContext {
  /** Company ng student (null = wala, undefined = hindi alam) */
  companyOf: (studentId: number) => string | null | undefined;
  status: StatusSource | null;
}

/** Pasok ba ang row sa lahat ng filter (AND; ang search at ang mga chip ng screen ay hiwalay at AND din) */
export function matchesTrackingFilters(
  s: FilterableStudent & { id: number; subjectCode?: string | null },
  f: TrackingFilterValue,
  ctx: TrackingRowContext,
): boolean {
  if (!matchesStudentFilters(s, f)) return false;
  if (!matchKey(courseKey(s.subjectCode), f.course)) return false;
  if (f.company) {
    const company = ctx.companyOf(s.id);
    // Hindi alam (hal. hindi pa dumarating ang datos ng Tracking): hindi isinasama
    if (company === undefined || !matchKey(companyKey(company), f.company)) return false;
  }
  return matchesStatus(ctx.status, f);
}

/** Ilang filter ang nakabukas (para sa badge ng Filters sa phone); ang Status at ang saklaw nito ay isa */
export function countTrackingFilters(f: TrackingFilterValue): number {
  return [f.status, f.company, f.course, f.subject, f.sex].filter((v) => v !== "").length;
}

export function trackingFiltersActive(f: TrackingFilterValue): boolean {
  return countTrackingFilters(f) > 0;
}

/** Para sa pagtukoy kung nagbago ang filter (hal. pag-alis ng nakatagong napili, pagbalik sa page 1) */
export function trackingFilterKey(f: TrackingFilterValue): string {
  return [f.subject, f.sex, f.status, f.status ? f.scope : "", f.company, f.course].join("\u0000");
}

/** Ang mga row ng isang view na may status bawat ID (Weekly, DTR): ang walang cell ay Assigned, gaya sa screen */
export function cellStatusSource(
  ids: readonly string[],
  cells: Record<string, { status: TrackingStatus } | undefined>,
): StatusSource {
  return { ids, statusOf: (id) => cells[id]?.status ?? "ASSIGNED" };
}
