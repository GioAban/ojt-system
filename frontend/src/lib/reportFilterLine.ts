// Linya ng mga filter na nakapi-print sa papel, PDF at Excel ng mga printable list at ng Annex D.
//
// - Lahat ng filter na naka-on: Subject code at Sex at birth (gaya ng chip sa screen), saka ang sariling filter ng
//   report sa ayos ng sidebar (Course, Company, Status, Deployment, Requirement, Result, Midterm, Final; sa Annex D:
//   Course, Company, Department, Status). Ang "Group by", ayos at mga column ay hindi filter at hindi ipini-print.
// - Walang filter = "" (walang ipini-print; pareho ang papel at Excel gaya ng dati).
// - Annex D: kapag may filter ng student at may mga row na tina-type sa report, sinasabi kung ilan ang hindi sakop.

import { HTE_FILTERS, departmentLabel, typedRowCount } from "@/lib/hteReport";
import { NONE, templateColumns, templateFilters } from "@/lib/listTemplates";
import { describeReportStudentFilters, studentFilterActive, studentFiltersOf } from "@/lib/reportStudentFilters";
import type { HteContent, ListContent, ReportSource } from "@/types/reports";

/** Pangunahing label sa papel: "Filters: ..." (ang Excel ay may sariling "Filters: " sa harap) */
export const FILTER_LINE_LABEL = "Filters";

/** "SEX AT BIRTH" -> "Sex at birth" (label ng column sa karaniwang anyo) */
const normalCase = (label: string) => (label ? label.charAt(0).toUpperCase() + label.slice(1).toLowerCase() : label);

/** Mga bahagi: una ang Subject code at Sex at birth, saka ang iba; pinagdudugtong ng " · " */
const joinParts = (parts: string[]) => parts.filter(Boolean).join(" · ");

/**
 * Printable list: ang linya ng mga filter na naka-on (walang "Filters: " sa harap); "" kapag walang filter.
 * Ang halaga ng filter ng listahan ay ang mismong teksto ng cell; ang walang laman ay "None" (gaya ng dropdown).
 */
export function listFilterLine(c: ListContent): string {
  const parts: string[] = [];
  if (studentFilterActive(c)) parts.push(describeReportStudentFilters(studentFiltersOf(c)));
  const labels = new Map(templateColumns(c.template).map((col) => [col.key, col.label]));
  // Ayos ng sidebar muna, saka ang iba pang nakatabing filter (ginagamit pa rin ng visibleUnits)
  const order = templateFilters(c.template).map((col) => col.key);
  const keys = [...order, ...Object.keys(c.filters).filter((k) => !order.includes(k))];
  for (const k of keys) {
    const v = c.filters[k];
    if (!v) continue;
    parts.push(`${normalCase(labels.get(k) ?? k)}: ${v === NONE ? "None" : v}`);
  }
  return joinParts(parts);
}

/** Pangungusap sa Annex D tungkol sa mga row na tina-type (wala kapag 0) */
export function typedRowsSentence(count: number): string {
  if (count <= 0) return "";
  return count === 1
    ? "Includes 1 typed row not covered by these filters."
    : `Includes ${count} typed rows not covered by these filters.`;
}

/**
 * Annex D (report at list): ang linya ng mga filter na naka-on; "" kapag walang filter.
 * Company at Department ay naka-save bilang id: pangalan mula sa datos ng system (gaya ng dropdown).
 * Kapag may Subject code o Sex at birth at may N na row na tina-type: "... Includes N typed rows not covered by these filters."
 */
export function hteFilterLine(c: HteContent, source: ReportSource): string {
  const parts: string[] = [];
  const byStudent = studentFilterActive(c);
  if (byStudent) parts.push(describeReportStudentFilters(studentFiltersOf(c)));
  const companies = new Map(source.data.companies.map((x) => [String(x.id), x]));
  const departments = new Map(source.data.departments.map((d) => [String(d.id), d]));
  const companyName = (id: string) => {
    const found = companies.get(id);
    return found ? found.name || "Unnamed company" : id;
  };
  const filters = c.filters ?? {};
  const order: string[] = HTE_FILTERS.map((f) => f.key);
  const labels = new Map<string, string>(HTE_FILTERS.map((f) => [f.key, f.label]));
  for (const k of [...order, ...Object.keys(filters).filter((x) => !order.includes(x))]) {
    const v = filters[k];
    if (!v) continue;
    let value = v;
    if (k === "company") value = companyName(v);
    else if (k === "department") {
      const d = departments.get(v);
      value = d ? `${companyName(String(d.companyId))} – ${departmentLabel(d.name)}` : v;
    }
    parts.push(`${labels.get(k) ?? normalCase(k)}: ${value}`);
  }
  const line = joinParts(parts);
  if (!line) return "";
  const typed = byStudent ? typedRowsSentence(typedRowCount(c)) : "";
  return typed ? `${line}. ${typed}` : line;
}
