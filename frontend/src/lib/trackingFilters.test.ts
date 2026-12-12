import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { TrackingFilterBar } from "@/components/tracking/TrackingFilterBar";
import { NoStudentsMatch } from "@/components/students/StudentFilterSelects";
import { NONE } from "@/lib/studentFilters";
import {
  buildCompanyOptions,
  buildCourseOptions,
  buildTrackingFilterOptions,
  cellStatusSource,
  companyKey,
  countTrackingFilters,
  matchesStatus,
  matchesTrackingFilters,
  NO_COMPANY_LABEL,
  NO_TRACKING_FILTERS,
  STATUS_FILTER_OPTIONS,
  trackingFilterKey,
  trackingFiltersActive,
  type TrackingFilterValue,
} from "@/lib/trackingFilters";

// Mga filter ng Tracking: Status, Company, Course, Subject code, Sex at birth

const src = (p: string) => readFileSync(resolve(__dirname, "..", p), "utf8").replace(/\r\n/g, "\n");
const F = (over: Partial<TrackingFilterValue>): TrackingFilterValue => ({ ...NO_TRACKING_FILTERS, ...over });

const LONG = "Pangasinan Provincial Government – Provincial Information and Communications Technology Office (Lingayen)";
const students = [
  { id: 1, subjectCode: "BSIT 4A", ojtSubjectCode: "C223", gender: "F", companyName: "Bituin Motors" },
  { id: 2, subjectCode: "bsit 4a ", ojtSubjectCode: "C224", gender: "Male", companyName: null },
  { id: 3, subjectCode: "BSCS 4B", ojtSubjectCode: null, gender: "Female", companyName: "  ayala   Land " },
  { id: 4, subjectCode: "", ojtSubjectCode: "C223", gender: null, companyName: LONG },
];
const companies = new Map<number, string | null>(students.map((s) => [s.id, s.companyName]));
const companyOf = (id: number) => (companies.has(id) ? companies.get(id)! : undefined);

describe("options", () => {
  it("Company: All companies, then No company / no agency, then the companies A–Z", () => {
    const o = buildCompanyOptions(students.map((s) => s.companyName));
    expect(o.map((x) => x.label)).toEqual(["All companies", NO_COMPANY_LABEL, "ayala Land", "Bituin Motors", LONG]);
    expect(o[1]).toEqual({ value: NONE, label: "No company / no agency" });
    // Kahit walang student na walang company, nandoon pa rin (alam na pagpipilian)
    expect(buildCompanyOptions(["B", "a"]).map((x) => x.label)).toEqual(["All companies", NO_COMPANY_LABEL, "a", "B"]);
    // Ang napili ay nananatili kahit nawala sa datos
    expect(buildCompanyOptions([], "Gone Inc.").map((x) => x.value)).toEqual(["", NONE, "Gone Inc."]);
  });

  it("Course: All courses, the courses A–Z (case and spaces ignored), No course last when some are blank", () => {
    expect(buildCourseOptions(students.map((s) => s.subjectCode)).map((x) => x.label))
      .toEqual(["All courses", "BSCS 4B", "BSIT 4A", "No course"]);
    expect(buildCourseOptions(["X"]).map((x) => x.label)).toEqual(["All courses", "X"]);
  });

  it("all five come from the semester's students; Status has the four statuses", () => {
    const o = buildTrackingFilterOptions(students);
    expect(o.subject.map((x) => x.label)).toEqual(["All subject codes", "C223", "C224", "No subject code"]);
    expect(o.sex.map((x) => x.label)).toEqual(["All sexes at birth", "Female", "Male", "Not set"]);
    expect(STATUS_FILTER_OPTIONS.map((x) => x.label)).toEqual(["All statuses", "Assigned", "For checking", "Checked", "Invalid"]);
  });
});

describe("matching", () => {
  const none = { companyOf, status: null };
  const ids = (f: TrackingFilterValue, ctx = none) => students.filter((s) => matchesTrackingFilters(s, f, ctx)).map((s) => s.id);

  it("no filter shows everyone", () => {
    expect(ids(NO_TRACKING_FILTERS)).toEqual([1, 2, 3, 4]);
    expect(trackingFiltersActive(NO_TRACKING_FILTERS)).toBe(false);
  });

  it("Company: a company, or No company / no agency (no department), or unknown = not shown", () => {
    expect(ids(F({ company: NONE }))).toEqual([2]);
    expect(ids(F({ company: "Bituin Motors" }))).toEqual([1]);
    expect(ids(F({ company: companyKey("  ayala   Land ")! }))).toEqual([3]);
    expect(ids(F({ company: LONG }))).toEqual([4]);
    const unknown = { companyOf: () => undefined, status: null };
    expect(ids(F({ company: NONE }), unknown)).toEqual([]);
    expect(ids(NO_TRACKING_FILTERS, unknown)).toEqual([1, 2, 3, 4]);
  });

  it("Course, Subject code and Sex at birth combine (AND)", () => {
    expect(ids(F({ course: "BSIT 4A" }))).toEqual([1, 2]);
    expect(ids(F({ course: NONE }))).toEqual([4]);
    expect(ids(F({ course: "BSIT 4A", sex: "Female" }))).toEqual([1]);
    expect(ids(F({ subject: "C223", company: NONE }))).toEqual([]);
  });

  it("Status: any requirement / week / month, or the one chosen; N/A never matches", () => {
    const cells = { "10": { status: "CHECKED" as const }, "11": { status: "FOR_CHECKING" as const } };
    const src3 = cellStatusSource(["10", "11", "12"], cells);
    expect(src3.statusOf("12")).toBe("ASSIGNED");
    expect(matchesStatus(src3, { status: "FOR_CHECKING", scope: "" })).toBe(true);
    expect(matchesStatus(src3, { status: "FOR_CHECKING", scope: "10" })).toBe(false);
    expect(matchesStatus(src3, { status: "ASSIGNED", scope: "" })).toBe(true);
    expect(matchesStatus(src3, { status: "INVALID", scope: "" })).toBe(false);
    const withNa = { ids: ["1", "2"], statusOf: (id: string) => (id === "2" ? null : "CHECKED" as const) };
    expect(matchesStatus(withNa, { status: "ASSIGNED", scope: "" })).toBe(false);
    expect(matchesStatus(withNa, { status: "ASSIGNED", scope: "2" })).toBe(false);
    expect(matchesStatus(null, { status: "CHECKED", scope: "" })).toBe(false);
    expect(matchesStatus(null, { status: "", scope: "" })).toBe(true);
  });

  it("the count for the phone badge and the key that drops hidden students from the selection", () => {
    expect(countTrackingFilters(F({ status: "CHECKED", scope: "5", company: NONE, sex: "Male" }))).toBe(3);
    expect(countTrackingFilters(F({ scope: "5" }))).toBe(0);
    expect(trackingFilterKey(F({ scope: "5" }))).toBe(trackingFilterKey(NO_TRACKING_FILTERS));
    expect(trackingFilterKey(F({ status: "CHECKED", scope: "5" }))).not.toBe(trackingFilterKey(F({ status: "CHECKED" })));
  });
});

describe("the filter bar", () => {
  const options = buildTrackingFilterOptions(students);
  const render = (value: TrackingFilterValue, extra = {}) =>
    renderToStaticMarkup(createElement(TrackingFilterBar, {
      value, options, onChange: () => {}, onClear: () => {},
      scope: { label: "Requirement", anyLabel: "Any requirement", options: [{ value: "7", label: "Medical certificate" }] },
      shown: 3, total: 40, ...extra,
    }));

  it("no filter: Showing X of Y, nothing highlighted, no Clear filters, no requirement select, no badge", () => {
    const html = render(NO_TRACKING_FILTERS, { shown: 40 });
    expect(html).toContain("Showing 40 of 40 students");
    expect(html).not.toContain("data-active");
    expect(html).not.toContain("Clear filters");
    expect(html).not.toContain("Any requirement");
    expect(html).toContain('aria-label="Filters"');
    for (const l of ["Filter by status", "Filter by company", "Filter by course", "Filter by subject code", "Filter by sex at birth"]) {
      expect(html).toContain(`aria-label="${l}"`);
    }
  });

  it("with filters: highlighted, Clear filters, phone badge count, the requirement select appears with a status", () => {
    const html = render(F({ status: "ASSIGNED", company: LONG, sex: "Female" }));
    expect(html.match(/data-active="true"/g)?.length).toBe(3);
    expect(html).toContain("Clear filters");
    expect(html).toContain('aria-label="Filters, 3 on"');
    expect(html).toContain("Any requirement");
    expect(html).toContain("Showing 3 of 40 students");
    // Mahabang company: putol sa select, buo sa title
    expect(html).toContain(`title="Company: ${LONG}"`);
    expect(html).toContain("[&amp;_select]:truncate");
  });

  it("Clear filters also shows when only the search or a chip is on", () => {
    expect(render(NO_TRACKING_FILTERS, { extraActive: true })).toContain("Clear filters");
  });

  it("the empty result message", () => {
    const html = renderToStaticMarkup(createElement(NoStudentsMatch, { onClear: () => {} }));
    expect(html).toContain("No students match these filters.");
    expect(html).toContain("Clear filters");
  });
});

describe("wiring on Tracking", () => {
  const t = src("pages/coordinator/Tracking.tsx");

  it("one set of filters for every view; reset when the semester, tab or view changes", () => {
    expect(t).toContain("semesterId === null ? null : `${semesterId}|${type}|${activeView}`,");
    const hook = src("hooks/useTrackingFilters.ts");
    expect(hook).toMatch(/if \(prevScope !== scope\) \{\s*setPrevScope\(scope\);\s*if \(prevScope !== null\) setFilters\(NO_TRACKING_FILTERS\);/);
    expect(hook).not.toMatch(/localStorage\.|sessionStorage\.|useSearchParams\(/);
    // Ang lumang dalawang select sa toolbar ay nasa filter bar na
    expect(t).not.toContain("<StudentFilterSelects");
    for (const p of ["WeeklyPanel", "DtrPanel", "EvaluationPanel"]) {
      expect(t).toMatch(new RegExp(`<${p}[\\s\\S]*?filters=\\{filterValue\\}\\s*companyOf=\\{companyOf\\}\\s*filterBar=\\{filterBar\\}`));
    }
  });

  it("the For checking / Invalid chips and ?need= are the Status filter on any requirement", () => {
    expect(t).toContain('onClick: () => toggleNeed("FOR_CHECKING"),');
    expect(t).toContain('onClick: () => toggleNeed("INVALID"),');
    expect(t).toContain('readParam<NeedFilter>("need", ["all", "checking", "invalid"], "all")');
    expect(t).toMatch(/useUrlState\(\s*\{[^}]*need: needFilter/);
  });

  it("counts follow the filters (except their own); with no filter they are all students, as before", () => {
    expect(t).toContain('const statusBase = trackingFilters.active\n    ? allStudents.filter((s) => matchesBar(s, { ...filterValue, status: "", scope: "" }))\n    : allStudents;');
    expect(t).toContain('count: statusBase.filter((s) => hasStatus(s, "FOR_CHECKING")).length,');
    expect(t).toContain("with: companyBase.filter((s) => s.companyName !== null).length,");
  });

  it("selection and bulk actions: only the shown students; hidden ones leave the selection", () => {
    for (const f of ["pages/coordinator/Tracking.tsx", "components/tracking/WeeklyPanel.tsx", "components/tracking/DtrPanel.tsx", "components/tracking/EvaluationPanel.tsx"]) {
      expect(src(f), f).toMatch(/useRowSelection\(\s*filtered\.map\(\(s\) => s\.id\),\s*pageRows\.map\(\(s\) => s\.id\),\s*[^,]+,\s*(trackingFilterKey\(filterValue\)|filtersKey),\s*\)/);
    }
    expect(src("components/tracking/EvaluationPanel.tsx")).toContain('trackingFiltersActive(filters) ? " shown with these filters"');
  });

  it("each view gives the Status its own scope", () => {
    expect(t).toContain('anyLabel: "Any requirement",');
    expect(src("components/tracking/WeeklyPanel.tsx")).toContain('anyLabel: "Any week",');
    expect(src("components/tracking/DtrPanel.tsx")).toContain('anyLabel: "Any month",');
    expect(src("components/tracking/EvaluationPanel.tsx")).toContain("{data && filterBar(null, filtered.length, data.students.length)}");
  });

  it("view only: no request is made by the filters", () => {
    for (const f of ["lib/trackingFilters.ts", "hooks/useTrackingFilters.ts", "components/tracking/TrackingFilterBar.tsx"]) {
      expect(src(f), f).not.toMatch(/\bapi\.|fetch\(/);
    }
  });
});
