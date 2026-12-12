/**
 * Filter ng Subject code at Sex at birth sa mga printable list. Ginagamit ang tuntunin ng lib/studentFilters.ts
 * (pareho ng Students, Tracking at Student work), pero sa report ito naka-save (content.studentFilters).
 *
 * - Ang sinusuri ay ang KASALUKUYANG record ng student (source.data.students[].gender at
 *   source.lists.students[].ojtSubjectCode, pinagtugma ayon sa id), hindi ang teksto sa table. Kaya gumagana ito
 *   sa lumang listahan na walang cell na "SUBJECT CODE", at ang edit sa report lang ay hindi nagbabago kung sino ang kasama.
 * - Ang row na walang student (walang refs) ay hindi apektado. Ang student na wala na sa system ay nakatago
 *   habang may filter ng student.
 */

import {
  buildStudentFilterOptions, describeFilters, filtersActive, matchesStudentFilters, NO_FILTERS, NONE,
  type FilterableStudent, type StudentFilterOptions, type StudentFilterValue,
} from "@/lib/studentFilters";
import type { ListContent, ListRow, ReportSource } from "@/types/reports";

export interface ReportFilterStudent extends FilterableStudent {
  id: number;
}

/** Mga student ng semester ayon sa id (mula sa system, hindi sa naka-save na mga row) */
export type LiveStudents = ReadonlyMap<number, FilterableStudent>;

/** Ang mga student ng report na may Sex at birth at Subject code, mula sa datos ng system */
export function reportStudents(source: ReportSource): ReportFilterStudent[] {
  const extra = new Map(source.lists.students.map((s) => [s.id, s]));
  return source.data.students.map((s) => ({
    id: s.id,
    gender: s.gender,
    // Wala sa lumang kopya ng datos sa device: blangko ("No subject code")
    ojtSubjectCode: extra.get(s.id)?.ojtSubjectCode ?? "",
  }));
}

export function liveStudents(source: ReportSource): LiveStudents {
  return new Map(reportStudents(source).map((s) => [s.id, s]));
}

/** Ang naka-save na filter; ang lumang report na wala nito = lahat */
export function studentFiltersOf(c: Pick<ListContent, "studentFilters">): StudentFilterValue {
  const f = c.studentFilters;
  return f ? { subject: f.subject, sex: f.sex } : NO_FILTERS;
}

/** Sinusuri ang na-load na laman: object na may dalawang teksto; iba = wala */
export function parseStudentFilters(raw: unknown): StudentFilterValue | undefined {
  if (!raw || typeof raw !== "object" || Array.isArray(raw)) return undefined;
  const r = raw as Record<string, unknown>;
  return {
    subject: typeof r.subject === "string" ? r.subject : "",
    sex: typeof r.sex === "string" ? r.sex : "",
  };
}

/** Bagong filter; kapag "All" ang dalawa ay inaalis ang key, kaya bumabalik ang laman sa dating anyo */
export function withStudentFilters<T extends Pick<ListContent, "studentFilters">>(c: T, next: StudentFilterValue): T {
  const { studentFilters: _old, ...rest } = c;
  void _old;
  return (filtersActive(next) ? { ...rest, studentFilters: { subject: next.subject, sex: next.sex } } : rest) as T;
}

/** May filter ba ng student na umiiral */
export function studentFilterActive(c: Pick<ListContent, "studentFilters">): boolean {
  return filtersActive(studentFiltersOf(c));
}

/**
 * Pasok ba ang row: ang row na walang student ay laging pasok; ang student na wala sa `live` (wala na sa system,
 * o hindi ibinigay ang `live`) ay hindi pasok.
 */
export function rowPassesStudentFilters(row: Pick<ListRow, "refs">, f: StudentFilterValue, live: LiveStudents | undefined): boolean {
  if (!row.refs) return true;
  const s = live?.get(row.refs.studentId);
  return s !== undefined && matchesStudentFilters(s, f);
}

/** Mga pagpipilian mula sa mga student ng semester (pareho ng ibang screen) */
export function reportStudentFilterOptions(source: ReportSource, value: StudentFilterValue): StudentFilterOptions {
  return buildStudentFilterOptions(reportStudents(source), value);
}

/** "Subject code: C223-C224 · Sex at birth: Female"; walang laman kapag walang filter */
export function describeReportStudentFilters(f: StudentFilterValue): string {
  const parts: string[] = [];
  if (f.subject) {
    const v = describeFilters({ subject: f.subject, sex: "" });
    parts.push(f.subject === NONE ? v : `Subject code: ${v}`);
  }
  if (f.sex) {
    const v = describeFilters({ subject: "", sex: f.sex });
    parts.push(f.sex === NONE ? v : `Sex at birth: ${v}`);
  }
  return parts.join(" · ");
}
