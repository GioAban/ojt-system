/**
 * Filter ng Subject code at Sex at birth sa mga listahan ng student ng coordinator (Tracking, Students,
 * Student work / Weekly report / DTR). Pang-view lang: walang binabago sa datos, at ang mga pagpipilian ay
 * galing sa mga student mismo ng semester (walang nakasulat na listahan).
 *
 * - Subject code: `ojtSubjectCode` (column `ojt_subject_code`); isa lang bawat student, puwedeng blangko.
 *   Hindi pinapansin ang laki ng titik at ang espasyo sa dulo (naka-uppercase na ito kapag sine-save).
 * - Sex at birth: `gender` (iyon pa rin ang pangalan ng field). Ang "F"/"Female" at "M"/"Male" ay iisa,
 *   gaya ng RequirementAudience sa server; ang ibang laman ay sariling pagpipilian.
 */

/** Value ng "No subject code" / "Not set" */
export const NONE = "__none__";

export interface StudentFilterValue {
  /** "" = lahat; NONE = walang laman; iba = ang halaga (key) */
  subject: string;
  sex: string;
}

export const NO_FILTERS: StudentFilterValue = { subject: "", sex: "" };

export interface FilterableStudent {
  ojtSubjectCode?: string | null;
  gender?: string | null;
}

export interface FilterOption {
  value: string;
  label: string;
}

export interface StudentFilterOptions {
  subject: FilterOption[];
  sex: FilterOption[];
}

/** Key ng Subject code: walang espasyo sa gilid, malaking titik; null kapag blangko */
export function subjectKey(value: string | null | undefined): string | null {
  const v = (value ?? "").trim().replace(/\s+/g, " ").toUpperCase();
  return v ? v : null;
}

/** Key ng Sex at birth: "Female", "Male", ibang laman (as-is), o null kapag blangko */
export function sexKey(value: string | null | undefined): string | null {
  const v = (value ?? "").trim().replace(/\s+/g, " ");
  if (!v) return null;
  const low = v.toLowerCase();
  if (low === "female" || low === "f") return "Female";
  if (low === "male" || low === "m") return "Male";
  return v.charAt(0).toUpperCase() + v.slice(1).toLowerCase();
}

function optionsOf(keys: (string | null)[], all: string, none: string, selected: string): FilterOption[] {
  const values = [...new Set(keys.filter((k): k is string => k !== null))]
    .sort((a, b) => a.localeCompare(b, undefined, { numeric: true, sensitivity: "base" }));
  // Ang napili ay nananatiling nakikita kahit nawala na sa datos (hal. pagkatapos mag-reload)
  if (selected && selected !== NONE && !values.includes(selected)) values.push(selected);
  const out: FilterOption[] = [{ value: "", label: all }, ...values.map((v) => ({ value: v, label: v }))];
  if (keys.some((k) => k === null) || selected === NONE) out.push({ value: NONE, label: none });
  return out;
}

/** Mga pagpipilian mula sa mga student (ayos ayon sa abakada, "All …" muna, "No …"/"Not set" sa dulo kung mayroon) */
export function buildStudentFilterOptions(
  students: readonly FilterableStudent[],
  selected: StudentFilterValue = NO_FILTERS,
): StudentFilterOptions {
  return {
    subject: optionsOf(students.map((s) => subjectKey(s.ojtSubjectCode)), "All subject codes", "No subject code", selected.subject),
    sex: optionsOf(students.map((s) => sexKey(s.gender)), "All sexes at birth", "Not set", selected.sex),
  };
}

function matchOne(key: string | null, wanted: string) {
  if (!wanted) return true;
  if (wanted === NONE) return key === null;
  return key === wanted;
}

/** Pasok ba ang student sa dalawang filter (AND; ang search at status ng screen ay hiwalay at AND din) */
export function matchesStudentFilters(s: FilterableStudent, f: StudentFilterValue): boolean {
  return matchOne(subjectKey(s.ojtSubjectCode), f.subject) && matchOne(sexKey(s.gender), f.sex);
}

export function filtersActive(f: StudentFilterValue): boolean {
  return f.subject !== "" || f.sex !== "";
}

/** Para sa pagtukoy kung nagbago ang filter (hal. pag-alis ng nakatagong napili) */
export function filterKey(f: StudentFilterValue): string {
  return `${f.subject}\u0000${f.sex}`;
}

/** Maikling paglalarawan ng filter, hal. "C223-C224 · Female" (walang laman kapag walang filter) */
export function describeFilters(f: StudentFilterValue): string {
  const parts: string[] = [];
  if (f.subject) parts.push(f.subject === NONE ? "No subject code" : f.subject);
  if (f.sex) parts.push(f.sex === NONE ? "Sex at birth not set" : f.sex);
  return parts.join(" · ");
}

/**
 * Ang napili na nakikita, sa ayos ng nakikita. Ito lang ang binibilang ("N selected", mga confirmation) at
 * ang ipinapasa sa bulk action: ang nakatago ng filter o search ay hindi kailanman nababago.
 */
export function shownSelected(selected: ReadonlySet<number>, shownIds: readonly number[]): number[] {
  return shownIds.filter((id) => selected.has(id));
}

/** Ang mga ID na napili at nakikita pa (ginagamit kapag nagbago ang filter, para hindi bumalik ang natago) */
export function keepShown(selected: Iterable<number>, shownIds: readonly number[]): Set<number> {
  const shown = new Set(shownIds);
  return new Set([...selected].filter((id) => shown.has(id)));
}
