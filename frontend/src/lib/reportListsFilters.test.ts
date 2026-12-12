import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";
import { buildListContent, NONE as CELL_NONE, parseListContent, visibleUnits, type ListUnit } from "@/lib/listTemplates";
import { listLayout } from "@/lib/listLayout";
import { listCoverage } from "@/lib/reportCoverage";
import { listExcel } from "@/lib/reportExcel";
import { fixtureSource, FIXTURE_CONTEXT, FIXTURE_SPECS } from "@/lib/reportListsFixture";
import {
  describeReportStudentFilters, liveStudents, parseStudentFilters, reportStudentFilterOptions, reportStudents,
  rowPassesStudentFilters, studentFiltersOf, withStudentFilters,
} from "@/lib/reportStudentFilters";
import { NO_FILTERS, NONE } from "@/lib/studentFilters";
import type { ListContent, ListTemplate } from "@/types/reports";

// Subject code at Sex at birth sa anim na printable list (commit 1 ng mga filter ng Reports)

// Walang canvas sa node: tantiyang lapad ang gamit ng listLayout (pareho sa lahat ng pinaghahambing dito)
(globalThis as unknown as { document?: unknown }).document ??= { createElement: () => ({ getContext: () => null }) };

const LISTS: ListTemplate[] = ["list-students", "list-per-hte", "list-deployment", "list-requirements", "list-dtr", "list-evaluation"];
const SOURCE = fixtureSource();
const LIVE = liveStudents(SOURCE);

const src = (p: string) => readFileSync(resolve(__dirname, "..", p), "utf8");

function content(t: ListTemplate, patch: Partial<ListContent> = {}): ListContent {
  return { ...buildListContent(t, SOURCE), generatedAt: 0, ...patch };
}

/** Gaya ng pag-save at pagbukas ulit: JSON at ang parse ng editor */
const reopen = (c: ListContent) => parseListContent(JSON.parse(JSON.stringify(c)))!;

const ids = (units: ListUnit[]) => [...new Set(units.flatMap((u) => (u.kind === "row" && u.row.refs ? [u.row.refs.studentId] : [])))];
const brief = (units: ListUnit[]) => units.map((u) => (u.kind === "group" ? `G ${u.label} (${u.count})` : `R ${u.row.id} #${u.number}`));

describe("options come from the semester's live students", () => {
  it("lists every subject code and sex once, sorted, All first and the blank choice last", () => {
    const o = reportStudentFilterOptions(SOURCE, NO_FILTERS);
    // "c223-c224 " ay kapareho ng "C223-C224"; "F" ay Female; "male" ay Male
    expect(o.subject.map((x) => x.label)).toEqual(["All subject codes", "C223-C224", "C225", "C226", "No subject code"]);
    expect(o.subject.at(-1)?.value).toBe(NONE);
    expect(o.sex.map((x) => x.label)).toEqual(["All sexes at birth", "Female", "Male", "Not set"]);
  });

  it("keeps a saved value listed when no student has it any more", () => {
    const o = reportStudentFilterOptions(SOURCE, { subject: "C999", sex: "" });
    expect(o.subject.map((x) => x.value)).toContain("C999");
  });

  it("joins gender and the subject code by student id", () => {
    expect(reportStudents(SOURCE).find((s) => s.id === 3)).toEqual({ id: 3, gender: "F", ojtSubjectCode: "c223-c224 " });
  });

  it("does not take the options from the saved rows", () => {
    const c = content("list-students");
    const oldRows = c.rows.map((r) => ({ ...r, cells: { ...r.cells, ojtSubjectCode: "STALE", gender: "STALE" } }));
    expect(oldRows.length).toBeGreaterThan(0);
    const labels = reportStudentFilterOptions(SOURCE, NO_FILTERS).subject.map((x) => x.label);
    expect(labels).not.toContain("STALE");
  });
});

describe("filtering by the live student values", () => {
  it.each(LISTS)("%s: Subject code, Sex at birth and their blank choices", (t) => {
    const pick = (subject: string, sex: string) => ids(visibleUnits(content(t, { studentFilters: { subject, sex } }), LIVE)).sort((a, b) => a - b);
    expect(pick("C223-C224", "")).toEqual([1, 2, 3]);
    expect(pick("", "Female")).toEqual([1, 3, 6, 8, 10]);
    expect(pick("", "Male")).toEqual([2, 4, 7]);
    expect(pick(NONE, "")).toEqual([6, 7]);
    expect(pick("", NONE)).toEqual([5, 9]);
    expect(pick("C225", "Female")).toEqual([10]);
    expect(pick("C226", "Male")).toEqual([]);
  });

  it("combines with the list's own filters (AND)", () => {
    const f = (t: ListTemplate, filters: Record<string, string>, subject: string, sex: string) =>
      ids(visibleUnits(content(t, { filters, studentFilters: { subject, sex } }), LIVE)).sort((a, b) => a - b);
    expect(f("list-per-hte", { company: "Bayan Systems" }, "C225", "")).toEqual([5]);
    expect(f("list-students", { status: "Deployed" }, "", "Female")).toEqual([1, 8]);
    expect(f("list-students", { section: "IT 4B" }, "C225", "")).toEqual([4, 5, 10]);
    expect(f("list-students", { company: CELL_NONE }, "", "Male")).toEqual([4, 7]);
    expect(f("list-deployment", { deployment: "Not yet deployed" }, "", "Male")).toEqual([4, 7]);
    expect(f("list-dtr", { company: "Armada Logics" }, "C223-C224", "")).toEqual([1, 2]);
    expect(f("list-evaluation", { midterm: "Evaluated" }, "", "Female")).toEqual([8]);
    expect(f("list-requirements", { requirement: "Initial: Resume", result: "Evaluated" }, "C226", "")).toEqual([8]);
  });

  it("works on an old saved list whose rows have no SUBJECT CODE cell", () => {
    const c = content("list-students");
    const old = reopen({ ...c, rows: c.rows.map((r) => { const cells = { ...r.cells }; delete cells.ojtSubjectCode; return { ...r, cells }; }) });
    expect(old.rows.every((r) => !("ojtSubjectCode" in r.cells))).toBe(true);
    expect(ids(visibleUnits({ ...old, studentFilters: { subject: "C225", sex: "" } }, LIVE)).sort((a, b) => a - b)).toEqual([4, 5, 10]);
    expect(ids(visibleUnits({ ...old, studentFilters: { subject: NONE, sex: "" } }, LIVE)).sort((a, b) => a - b)).toEqual([6, 7]);
  });

  it("ignores report-only edits to the SEX AT BIRTH and SUBJECT CODE cells", () => {
    const c = content("list-students", {
      columns: ["name", "gender", "ojtSubjectCode"],
      overrides: { "2": { gender: "FEMALE", ojtSubjectCode: "C226" } },
    });
    expect(ids(visibleUnits({ ...c, studentFilters: { subject: "", sex: "Female" } }, LIVE))).not.toContain(2);
    expect(ids(visibleUnits({ ...c, studentFilters: { subject: "C226", sex: "" } }, LIVE))).not.toContain(2);
    expect(ids(visibleUnits({ ...c, studentFilters: { subject: "C223-C224", sex: "Male" } }, LIVE))).toEqual([2]);
  });

  it("hides students no longer in the system while a student filter is on, and only then", () => {
    const c = content("list-students");
    const without10 = liveStudents(fixtureSource(FIXTURE_SPECS.filter((s) => s.id !== 10)));
    expect(ids(visibleUnits(c, without10))).toContain(10);
    expect(ids(visibleUnits({ ...c, studentFilters: { subject: "C225", sex: "" } }, without10))).not.toContain(10);
  });

  it("keeps rows that have no student, as before", () => {
    const c = content("list-students");
    const loose = { id: "manual-1", group: "", groupOrder: 0, cells: { name: "VISITOR" } };
    const units = visibleUnits({ ...c, rows: [...c.rows, loose], studentFilters: { subject: "C226", sex: "" } }, LIVE);
    expect(units.some((u) => u.kind === "row" && u.row.id === "manual-1")).toBe(true);
    expect(rowPassesStudentFilters({}, { subject: "C226", sex: "" }, LIVE)).toBe(true);
  });

  it("hides every student row when the live students are missing (never shows the unfiltered list)", () => {
    const c = content("list-students", { studentFilters: { subject: "C225", sex: "" } });
    expect(visibleUnits(c)).toEqual([]);
  });
});

describe("numbering and group counts after filtering", () => {
  it("restarts numbers in each group and counts only shown rows", () => {
    const c = content("list-per-hte", { studentFilters: { subject: "", sex: "Female" } });
    expect(brief(visibleUnits(c, LIVE))).toEqual([
      "G Armada Logics (3)", "R 1 #1", "R 8 #2", "R 10 #3",
      "G Bayan Systems (1)", "R 3 #1",
      "G No HTE yet (1)", "R 6 #1",
    ]);
  });

  it("Requirements Status filters every requirement's rows by the student", () => {
    const c = content("list-requirements", { studentFilters: { subject: "C223-C224", sex: "" } });
    expect(brief(visibleUnits(c, LIVE))).toEqual([
      "G Initial: Resume (3)", "R 1-501 #1", "R 2-501 #2", "R 3-501 #3",
      "G Post-Deployment: Narrative report (3)", "R 1-502 #1", "R 2-502 #2", "R 3-502 #3",
    ]);
  });

  it("an empty result has no units, so the sheet prints its existing empty message", () => {
    const c = content("list-dtr", { studentFilters: { subject: "C226", sex: "Male" } });
    expect(visibleUnits(c, LIVE)).toEqual([]);
    expect(listExcel(c, "T", FIXTURE_CONTEXT, LIVE).tables[0].rows).toEqual([]);
    expect(src("components/reports/ListSheet.tsx")).toContain(
      '{units.length === 0 && <div style={{ marginTop: 16, textAlign: "center", fontStyle: "italic" }}>No records match these filters.</div>}',
    );
  });

  it("Excel follows the same filtered rows", () => {
    const c = content("list-per-hte", { studentFilters: { subject: "", sex: "Female" } });
    const rows = listExcel(c, "T", FIXTURE_CONTEXT, LIVE).tables[0].rows;
    expect(rows.filter((r) => "group" in r).map((r) => (r as { group: string }).group))
      .toEqual(["Armada Logics (3)", "Bayan Systems (1)", "No HTE yet (1)"]);
    expect(rows.filter((r) => "cells" in r)).toHaveLength(5);
  });
});

describe("saved with the report", () => {
  it("keeps studentFilters when saved and reopened (and when duplicated, which copies the content as is)", () => {
    const c = content("list-evaluation", { studentFilters: { subject: "C225", sex: NONE } });
    const again = reopen(c);
    expect(again.studentFilters).toEqual({ subject: "C225", sex: NONE });
    expect(reopen(again).studentFilters).toEqual({ subject: "C225", sex: NONE });
  });

  it("an old report without the key is All, and reopens unchanged", () => {
    const old = content("list-students");
    expect("studentFilters" in old).toBe(false);
    const again = reopen(old);
    expect("studentFilters" in again).toBe(false);
    expect(studentFiltersOf(again)).toEqual(NO_FILTERS);
    expect(JSON.stringify(again)).toBe(JSON.stringify(reopen(again)));
  });

  it("drops a broken value and fills missing parts", () => {
    expect(parseStudentFilters("C225")).toBeUndefined();
    expect(parseStudentFilters(null)).toBeUndefined();
    expect(parseStudentFilters([])).toBeUndefined();
    expect(parseStudentFilters({ subject: 5 })).toEqual({ subject: "", sex: "" });
  });

  it("choosing All for both removes the key, so the content is back to its old shape", () => {
    const c = content("list-students");
    const on = withStudentFilters(c, { subject: "C225", sex: "" });
    expect(on.studentFilters).toEqual({ subject: "C225", sex: "" });
    const off = withStudentFilters(on, NO_FILTERS);
    expect(JSON.stringify(off)).toBe(JSON.stringify(c));
  });
});

describe("Clear filters and the hidden count", () => {
  it("counts students hidden by the new filters", () => {
    const c = content("list-students", { studentFilters: { subject: "C223-C224", sex: "" } });
    expect(listCoverage(c, SOURCE).hidden).toBe(7);
    expect(listCoverage(content("list-students"), SOURCE).hidden).toBe(0);
  });

  it("Clear filters and the section's Reset clear the new filters too", () => {
    const b = src("components/reports/ListBuilder.tsx");
    expect(b).toContain('const clearFilters = (cur: ListContent) => withStudentFilters({ ...cur, filters: {} }, { subject: "", sex: "" });');
    expect(b).toContain('onClearFilters: () => mutate(clearFilters, "filters"),');
    expect(b).toContain('<SettingsSection title="Data and filters" count={shown} onReset={() => mutate(clearFilters)}>');
  });
});

describe("with no student filter, every output is exactly as before", () => {
  // Ang ayos ng mga row sa HEAD (bago ang pagbabagong ito), para sa datos ng fixture
  const GOLDEN: Record<ListTemplate, string[]> = {
    "list-students": ["R 1 #1", "R 2 #2", "R 3 #3", "R 4 #4", "R 5 #5", "R 6 #6", "R 7 #7", "R 8 #8", "R 9 #9", "R 10 #10"],
    "list-per-hte": ["G Armada Logics (4)", "R 1 #1", "R 2 #2", "R 8 #3", "R 10 #4", "G Bayan Systems (3)", "R 3 #1", "R 5 #2", "R 9 #3", "G No HTE yet (3)", "R 4 #1", "R 6 #2", "R 7 #3"],
    "list-deployment": ["G Deployed (6)", "R 1 #1", "R 2 #2", "R 3 #3", "R 5 #4", "R 8 #5", "R 10 #6", "G Not yet deployed (4)", "R 4 #1", "R 6 #2", "R 7 #3", "R 9 #4"],
    "list-requirements": [
      "G Initial: Resume (10)", ...Array.from({ length: 10 }, (_, i) => `R ${i + 1}-501 #${i + 1}`),
      "G Post-Deployment: Narrative report (10)", ...Array.from({ length: 10 }, (_, i) => `R ${i + 1}-502 #${i + 1}`),
    ],
    "list-dtr": ["R 1 #1", "R 2 #2", "R 3 #3", "R 4 #4", "R 5 #5", "R 6 #6", "R 7 #7", "R 8 #8", "R 9 #9", "R 10 #10"],
    "list-evaluation": ["R 1 #1", "R 2 #2", "R 3 #3", "R 4 #4", "R 5 #5", "R 6 #6", "R 7 #7", "R 8 #8", "R 9 #9", "R 10 #10"],
  };

  const variants = (t: ListTemplate): Record<string, ListContent> => {
    const base = content(t);
    return {
      plain: base,
      cellFilters: { ...base, filters: { status: "Deployed", company: "Armada Logics" } },
      noneCompany: { ...base, filters: { company: CELL_NONE } },
      groupCompany: { ...base, groupBy: "company", columns: [...base.columns, "gender", "ojtSubjectCode"] },
      groupNone: { ...base, groupBy: "none", sort: { key: "name", dir: "desc" } },
      overrides: { ...base, overrides: { [base.rows[0].id]: { gender: "MALE", ojtSubjectCode: "X1" } } },
      noNumbers: { ...base, display: { ...base.display, rowNumbers: false, striped: true } },
      oldRows: { ...base, rows: base.rows.map((r) => { const cells = { ...r.cells }; delete cells.ojtSubjectCode; return { ...r, cells }; }) },
      empty: { ...base, filters: { status: "Nothing like this" } },
    };
  };

  it.each(LISTS)("%s matches the order before this change", (t) => {
    expect(brief(visibleUnits(content(t), LIVE))).toEqual(GOLDEN[t]);
  });

  it.each(LISTS)("%s: units, layout, Excel and the hidden count are the same with and without the new path", (t) => {
    for (const [name, c] of Object.entries(variants(t))) {
      const explicitAll = { ...c, studentFilters: { subject: "", sex: "" } };
      const before = { units: visibleUnits(c), layout: listLayout(c), excel: listExcel(c, "T", FIXTURE_CONTEXT) };
      for (const next of [
        { units: visibleUnits(c, LIVE), layout: listLayout(c, LIVE), excel: listExcel(c, "T", FIXTURE_CONTEXT, LIVE) },
        { units: visibleUnits(explicitAll, LIVE), layout: listLayout(explicitAll, LIVE), excel: listExcel(explicitAll, "T", FIXTURE_CONTEXT, LIVE) },
      ]) {
        expect(JSON.stringify(next), `${t}/${name}`).toBe(JSON.stringify(before));
      }
      expect(listCoverage(explicitAll, SOURCE).hidden, `${t}/${name}`).toBe(listCoverage(c, SOURCE).hidden);
    }
  });
});

describe("wiring", () => {
  it("every place that lists the rows passes the live students", () => {
    const b = src("components/reports/ListBuilder.tsx");
    expect(b).toContain("const units = visibleUnits(c, live);");
    expect(b).toContain("{listLayout(c, live).tight && (");
    expect(b).toContain("listExcel(c, title || info.title, ctx, live)");
    expect(b.match(/<ListSheet\b[^>]*?students=\{live\}/gs)?.length).toBe(2);
    expect(b.match(/<ListSheet\b/g)?.length).toBe(2);
    expect(src("components/reports/ListSheet.tsx")).toContain("const units = visibleUnits(c, students);");
    expect(src("components/reports/ListSheet.tsx")).toContain("const layout = listLayout(c, students);");
    expect(src("lib/listLayout.ts")).toContain("const units = visibleUnits(c, live);");
    expect(src("lib/reportCoverage.ts")).toContain("visibleUnits(content, liveStudents(source))");
  });

  // Ang linya ng filter sa papel at Excel ay mula sa commit 3 (reportFilterLine.test.ts); ang chip ay sa screen lang
  it("the on-screen chip is not on the paper or in Excel", () => {
    expect(src("components/reports/ListSheet.tsx")).not.toMatch(/ReportFilterChip|describeReportStudentFilters|studentFilters/);
    expect(src("lib/reportExcel.ts")).not.toMatch(/describeReportStudentFilters|studentFilters|Filtered/);
    expect(src("components/reports/ReportStudentFilters.tsx")).toContain("print:hidden");
  });

  // Ang Annex D ay may sariling filter mula sa commit 2 (reportHteFilters.test.ts) at linya sa papel mula sa commit 3;
  // ang Annex C ay hindi pa rin nagagalaw, at walang chip o filter ng listahan sa papel ng Annex D
  it("Annex C is not touched, and the list filters are not on the Annex D sheet", () => {
    for (const f of ["components/reports/HteSheet.tsx",
      "components/reports/AnnualEditor.tsx", "components/reports/AnnualSheet.tsx", "lib/annualReport.ts"]) {
      expect(src(f), f).not.toMatch(/studentFilters|ReportStudentFilters|reportStudentFilters/);
    }
  });

  it("the chip uses the describeFilters wording", () => {
    expect(describeReportStudentFilters({ subject: "C223-C224", sex: "Female" })).toBe("Subject code: C223-C224 · Sex at birth: Female");
    expect(describeReportStudentFilters({ subject: NONE, sex: NONE })).toBe("No subject code · Sex at birth not set");
    expect(describeReportStudentFilters(NO_FILTERS)).toBe("");
  });
});
