/// <reference types="node" />
// Filter ng Subject code at Sex at birth sa mga listahan ng student ng coordinator: pang-view lang, AND sa
// search at status, at ang bulk ay para lang sa nakikita.
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";

import {
  NONE, NO_FILTERS, buildStudentFilterOptions, describeFilters, filterKey, filtersActive, keepShown,
  matchesStudentFilters, sexKey, shownSelected, subjectKey,
  type StudentFilterValue,
} from "@/lib/studentFilters";
import { NoStudentsMatch, StudentFilterSelects } from "@/components/students/StudentFilterSelects";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");

interface Row {
  id: number;
  name: string;
  status: "TURNED_IN" | "MISSING";
  ojtSubjectCode: string | null;
  gender: string;
}

/** 40 gawa-gawang student: 3 Subject code at walang Subject code, parehong sex, at ilang blangko */
function makeClass(): Row[] {
  // id % 4: 1 = C223-C224, 2 = C225, 3 = C10, 0 = walang Subject code
  const codes = [null, "C223-C224", "C225", "C10"];
  const rows: Row[] = [];
  for (let i = 1; i <= 40; i++) {
    rows.push({
      id: i,
      name: `Student ${i}`,
      status: i % 3 === 0 ? "TURNED_IN" : "MISSING",
      ojtSubjectCode: codes[i % 4],
      gender: i % 10 === 0 ? "" : i % 2 === 0 ? "Female" : i % 5 === 0 ? "m" : "Male",
    });
  }
  return rows;
}

/** Gaya ng mga screen: status filter AND search AND ang dalawang filter */
function screenFilter(rows: Row[], f: StudentFilterValue, search = "", status = "all") {
  const q = search.trim().toLowerCase();
  return rows.filter((s) =>
    matchesStudentFilters(s, f)
    && (status === "all" || s.status === status)
    && (!q || s.name.toLowerCase().includes(q)));
}

describe("subject code and sex at birth filters", () => {
  it("builds the options from the students themselves, sorted, with All first and None last", () => {
    const o = buildStudentFilterOptions(makeClass());
    expect(o.subject).toEqual([
      { value: "", label: "All subject codes" },
      { value: "C10", label: "C10" },
      { value: "C223-C224", label: "C223-C224" },
      { value: "C225", label: "C225" },
      { value: NONE, label: "No subject code" },
    ]);
    // "m" at "Male" ay iisa; ang blangko ay "Not set"
    expect(o.sex).toEqual([
      { value: "", label: "All sexes at birth" },
      { value: "Female", label: "Female" },
      { value: "Male", label: "Male" },
      { value: NONE, label: "Not set" },
    ]);
    // Walang nakasulat na listahan: ibang code, ibang pagpipilian; walang "No …" kapag lahat ay may laman
    const other = buildStudentFilterOptions([{ ojtSubjectCode: " x1 ", gender: "F" }, { ojtSubjectCode: "X1", gender: "female" }]);
    expect(other.subject.map((x) => x.label)).toEqual(["All subject codes", "X1"]);
    expect(other.sex.map((x) => x.label)).toEqual(["All sexes at birth", "Female"]);
    expect(buildStudentFilterOptions([]).subject).toEqual([{ value: "", label: "All subject codes" }]);
    // Ang napili ay nananatiling nakikita kahit wala na sa datos
    expect(buildStudentFilterOptions([], { subject: "C9", sex: NONE }).subject.map((x) => x.value)).toEqual(["", "C9"]);
    expect(buildStudentFilterOptions([], { subject: "C9", sex: NONE }).sex.map((x) => x.value)).toEqual(["", NONE]);
  });

  it("normalises like the server: case and spaces of the code, F/M for sex", () => {
    expect(subjectKey("  c223-c224 ")).toBe("C223-C224");
    expect(subjectKey("   ")).toBeNull();
    expect(subjectKey(null)).toBeNull();
    expect(sexKey(" f ")).toBe("Female");
    expect(sexKey("MALE")).toBe("Male");
    expect(sexKey("")).toBeNull();
    expect(sexKey(undefined)).toBeNull();
  });

  it("filters by subject code, sex, none, and both together", () => {
    const rows = makeClass();
    const only = (f: StudentFilterValue) => screenFilter(rows, f).map((s) => s.id);
    expect(only(NO_FILTERS)).toHaveLength(40);
    expect(only({ subject: "C225", sex: "" })).toEqual(rows.filter((s) => s.ojtSubjectCode === "C225").map((s) => s.id));
    expect(only({ subject: NONE, sex: "" })).toEqual(rows.filter((s) => s.ojtSubjectCode === null).map((s) => s.id));
    expect(only({ subject: "", sex: NONE })).toEqual([10, 20, 30, 40]);
    const both = only({ subject: "C225", sex: "Female" });
    expect(both.length).toBeGreaterThan(0);
    for (const id of both) {
      const s = rows[id - 1];
      expect(s.ojtSubjectCode).toBe("C225");
      expect(sexKey(s.gender)).toBe("Female");
    }
    expect(only({ subject: "C225", sex: "Male" })).toEqual(
      rows.filter((s) => s.ojtSubjectCode === "C225" && sexKey(s.gender) === "Male").map((s) => s.id));
  });

  it("combines with the search and the status filter (AND)", () => {
    const rows = makeClass();
    const f = { subject: "C223-C224", sex: "" };
    const withStatus = screenFilter(rows, f, "", "TURNED_IN");
    expect(withStatus.every((s) => s.ojtSubjectCode === "C223-C224" && s.status === "TURNED_IN")).toBe(true);
    expect(withStatus.map((s) => s.id)).toEqual(
      rows.filter((s) => s.ojtSubjectCode === "C223-C224" && s.status === "TURNED_IN").map((s) => s.id));
    // "Student 1" ay tumutugma sa 1, 10-19; sa C223-C224 lang (id % 4 === 1): 1, 13, 17
    expect(screenFilter(rows, f, "student 1").map((s) => s.id)).toEqual([1, 13, 17]);
    expect(screenFilter(rows, f, "student 1", "TURNED_IN").map((s) => s.id)).toEqual([]);
    expect(screenFilter(rows, { subject: "C225", sex: "Female" }, "nobody")).toEqual([]);
  });

  it("Select all and bulk actions only touch the students shown; hidden ones never come back selected", () => {
    const rows = makeClass();
    // Ang C225 lang ang nakikita (10 student), at pinindot ang "Select all (N)"
    const f1 = { subject: "C225", sex: "" };
    const shown1 = screenFilter(rows, f1).map((s) => s.id);
    expect(shown1).toEqual([2, 6, 10, 14, 18, 22, 26, 30, 34, 38]);
    // Napili na bago ang filter: 1 at 3 (nakatago na ngayon)
    let raw = new Set<number>([1, 3]);
    raw = new Set([...raw, ...shown1]);
    const bulk1 = shownSelected(raw, shown1);
    // Ang ipinapasa sa bulk, ang label at ang confirmation ay ang nakikita lang
    expect(bulk1).toEqual(shown1);
    expect(bulk1).not.toContain(1);
    expect(bulk1).not.toContain(3);
    expect(`Select all (${shown1.length})`).toBe("Select all (10)");
    expect(`${bulk1.length} selected`).toBe("10 selected");

    // Pinalitan ang filter (Female lang): ang natago (10 at 30, walang Sex at birth) ay inaalis sa pagpili
    const f2 = { subject: "C225", sex: "Female" };
    const shown2 = screenFilter(rows, f2).map((s) => s.id);
    expect(shown2).toEqual([2, 6, 14, 18, 22, 26, 34, 38]);
    raw = keepShown(raw, shown2);
    expect(shownSelected(raw, shown2)).toEqual(shown2);
    expect(`${shownSelected(raw, shown2).length} selected`).toBe("8 selected");

    // Inalis ang filter: ang mga natago (1, 3, 10, 30) ay hindi bumalik na napili
    const all = screenFilter(rows, NO_FILTERS).map((s) => s.id);
    expect(shownSelected(raw, all)).toEqual(shown2);
  });

  it("shows the two dropdowns and the empty state in the shared component", () => {
    const options = buildStudentFilterOptions(makeClass());
    const html = renderToStaticMarkup(createElement(StudentFilterSelects, {
      value: { subject: "C225", sex: "" }, options, onChange: () => {},
    }));
    expect(html).toContain('aria-label="Filter by subject code"');
    expect(html).toContain('aria-label="Filter by sex at birth"');
    expect(html.indexOf("All subject codes")).toBeLessThan(html.indexOf("C10"));
    expect(html.indexOf("C223-C224")).toBeLessThan(html.indexOf("No subject code"));
    expect(html.indexOf("All sexes at birth")).toBeLessThan(html.indexOf("Not set"));
    // Phone: nakapatong at buong lapad; desktop: magkatabi
    expect(html).toMatch(/class="flex w-full flex-col gap-2 sm:w-auto sm:flex-row/);
    const stacked = renderToStaticMarkup(createElement(StudentFilterSelects, {
      stacked: true, value: NO_FILTERS, options, onChange: () => {},
    }));
    expect(stacked).not.toContain("sm:flex-row");

    const empty = renderToStaticMarkup(createElement(NoStudentsMatch, { onClear: () => {} }));
    expect(empty).toContain("No students match these filters");
    expect(empty).toMatch(/<button[^>]*type="button"[^>]*>Clear filters<\/button>/);

    expect(filtersActive(NO_FILTERS)).toBe(false);
    expect(filtersActive({ subject: "", sex: "Male" })).toBe(true);
    expect(filterKey({ subject: "a", sex: "" })).not.toBe(filterKey({ subject: "", sex: "a" }));
    expect(describeFilters({ subject: "C225", sex: "Female" })).toBe("C225 · Female");
    expect(describeFilters({ subject: NONE, sex: NONE })).toBe("No subject code · Sex at birth not set");
  });

  it("is wired the same way on every screen", () => {
    const screens: Record<string, string> = {
      tracking: read("pages/coordinator/Tracking.tsx"),
      students: read("pages/coordinator/Students.tsx"),
      submissions: read("pages/coordinator/RequirementSubmissions.tsx"),
      weekly: read("components/tracking/WeeklyPanel.tsx"),
      dtr: read("components/tracking/DtrPanel.tsx"),
      evaluation: read("components/tracking/EvaluationPanel.tsx"),
    };
    for (const [name, src] of Object.entries(screens)) {
      // Tracking at ang mga view nito: ang mga filter ng Tracking (kasama ang Subject code at Sex at birth)
      expect(src, name).toContain(["students", "submissions"].includes(name) ? "matchesStudentFilters(s, " : "matchesTrackingFilters(s, ");
      expect(src, name).toContain("NoStudentsMatch");
      // Walang localStorage o URL para sa filter na ito
      expect(src, name).not.toMatch(/localStorage[^\n]*(subject|sex)/i);
    }
    // Iisang component at hook sa Students at Submissions; ang Tracking ay may sariling filter bar (lib/trackingFilters),
    // na gumagamit ng parehong pagpipilian at pagtutugma (tingnan ang trackingFilters.test.ts)
    for (const name of ["students", "submissions"]) {
      expect(screens[name], name).toContain("<StudentFilterSelects");
      expect(screens[name], name).toMatch(/useStudentFilters\([^)]*\)/);
    }
    // Bumabalik sa "All" kapag nagpalit ng semester (Tracking, Students) o ng requirement (Submissions)
    expect(screens.tracking).toContain("const trackingFilters = useTrackingFilters(");
    expect(screens.students).toContain("useStudentFilters(students, String(semesterId))");
    expect(screens.submissions).toContain("useStudentFilters(data?.students, `${kind}:${requirementId ?? \"\"}`)");
    const hook = read("hooks/useStudentFilters.ts");
    expect(hook).not.toMatch(/localStorage\.|sessionStorage\.|useSearchParams\(|useUrlState\(/);
    expect(hook).toMatch(/if \(prevScope !== scope\) \{\s*setPrevScope\(scope\);\s*setFilters\(NO_FILTERS\);/);

    // Ang pagpili ay laging ang nakikita lang, at inaalis ang natago kapag nagbago ang filter
    for (const name of ["tracking", "weekly", "dtr", "evaluation"]) {
      expect(screens[name], name).toMatch(/useRowSelection\(\s*filtered\.map\(\(s\) => s\.id\),\s*pageRows\.map\(\(s\) => s\.id\),\s*[^,]+,\s*(trackingFilterKey\(filterValue\)|filtersKey),\s*\)/);
    }
    const selection = read("hooks/useRowSelection.ts");
    expect(selection).toContain("const selectedIds = shownSelected(raw, filteredIds);");
    expect(selection).toContain("setRaw((prev) => keepShown(prev, filteredIds));");
    // Submissions: ang bilang, ang confirmation ng hours at ang ipinapasa ay ang nakikita lang
    const subs = screens.submissions;
    expect(subs).toContain("const checkedIds = shownSelected(checked, filteredIds);");
    expect(subs).toContain("const studentIds = [...checkedIds];");
    expect(subs).toContain("{checkedIds.length} selected");
    expect(subs).toContain("count={checkedIds.length}");
    expect(subs).toContain("Select all ({filtered.length})");
    expect(subs).not.toMatch(/checked\.size/);
    expect(subs).not.toMatch(/\[\.\.\.checked\]/);
    // Isinasara ang nakabukas na student kapag natago ng filter
    expect(subs).toMatch(/if \(open && !matchesStudentFilters\(open, studentFilterValue\)\) setSelectedId\(null\);/);
    // Students: ang bulk bar ay tumatanggap lang ng nakikita
    expect(screens.students).toMatch(/const selectedRows = useMemo\(\(\) => \{\s*const ids = new Set\(shownSelected\(selectedIds, filtered\.map/);
    expect(screens.students).toContain("setSelectedIds((cur) => keepShown(cur, filtered.map((s) => s.id)));");
  }, 30_000);

  it("keeps photos, reports, exports and student screens out of it", () => {
    const shared = read("components/students/StudentFilterSelects.tsx") + read("lib/studentFilters.ts")
      + read("hooks/useStudentFilters.ts");
    expect(shared).not.toMatch(/@\/lib\/api|axios|photo|download/i);
    for (const f of ["pages/coordinator/Reports.tsx", "pages/coordinator/ReportEditor.tsx", "lib/studentsList.ts"]) {
      expect(read(f), f).not.toMatch(/StudentFilterSelects|useStudentFilters|matchesStudentFilters/);
    }
  }, 30_000);
});
