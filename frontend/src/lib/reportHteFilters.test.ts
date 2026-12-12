import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { TypedRowsNotice } from "@/components/reports/ReportStudentFilters";
import { buildHteContent, parseHteContent, typedRowCount, visibleHte } from "@/lib/hteReport";
import { hteCoverage } from "@/lib/reportCoverage";
import { hteExcel } from "@/lib/reportExcel";
import { fixtureSource, FIXTURE_CONTEXT, FIXTURE_SPECS } from "@/lib/reportListsFixture";
import { withStudentFilters } from "@/lib/reportStudentFilters";
import { NO_FILTERS, NONE } from "@/lib/studentFilters";
import type { HteContent, HteStudent, HteVariant } from "@/types/reports";

// Subject code at Sex at birth sa Annex D: "Report on the List of HTEs and Student Interns" at "List of HTEs"
// (commit 2 ng mga filter ng Reports)

const src = (p: string) => readFileSync(resolve(__dirname, "..", p), "utf8");

const SOURCE = fixtureSource();
// Ang report ay ginawa noong nasa system pa si student 11 (Kalaw); ngayon ay wala na siya
const GONE_SPEC = { id: 11, last: "Kalaw", first: "Ken", sex: "Male", subject: "C225", course: "IT 4B", status: "Deployed", company: 2 };
const SAVED_SOURCE = fixtureSource([...FIXTURE_SPECS, GONE_SPEC]);

/** Pareho ang mga id (ang newId ay random) */
function fixIds(c: HteContent): HteContent {
  return {
    ...c,
    groups: c.groups.map((g, gi) => ({ ...g, id: `g${gi}`, students: g.students.map((s, si) => ({ ...s, id: `s${gi}-${si}` })) })),
  };
}

const typedRow = (id: string, name: string): HteStudent => ({ id, studentId: null, name, program: "BSIT", gender: "", period: "", department: "" });

/** Annex D na may student na wala na sa system, dalawang row na tina-type, at isang company na tina-type */
function report(patch: Partial<HteContent> = {}): HteContent {
  const base = fixIds(parseHteContent(JSON.parse(JSON.stringify(buildHteContent(SAVED_SOURCE))))!);
  return {
    ...base,
    groups: [
      { ...base.groups[0], students: [...base.groups[0].students, typedRow("t1", "TYPED,ROW A")] },
      ...base.groups.slice(1),
      { id: "gt", companyId: null, name: "Typed Company", departments: ["Lab"], students: [typedRow("t2", "TYPED,ROW B")] },
    ],
    ...patch,
  };
}

const reopen = (c: HteContent) => parseHteContent(JSON.parse(JSON.stringify(c)))!;
const ids = (c: HteContent) => c.groups.flatMap((g) => g.students.flatMap((s) => (s.studentId === null ? [] : [s.studentId]))).sort((a, b) => a - b);
const typedShown = (c: HteContent) => c.groups.flatMap((g) => g.students.filter((s) => s.studentId === null).map((s) => s.name));
const groups = (c: HteContent) => c.groups.map((g) => [g.name, ...g.students.map((s) => s.name)]);
const shownWith = (subject: string, sex: string, patch: Partial<HteContent> = {}) =>
  visibleHte(report({ ...patch, studentFilters: { subject, sex } }), SOURCE);

describe("Annex D: filtering by the live student values", () => {
  it("Subject code, Sex at birth, their blank choices, combined and empty", () => {
    expect(ids(shownWith("C223-C224", ""))).toEqual([1, 2, 3]);
    expect(ids(shownWith("", "Female"))).toEqual([1, 3, 6, 8, 10]);
    expect(ids(shownWith("", "Male"))).toEqual([2, 4, 7]);
    expect(ids(shownWith(NONE, ""))).toEqual([6, 7]);
    expect(ids(shownWith("", NONE))).toEqual([5, 9]);
    expect(ids(shownWith("C225", "Female"))).toEqual([10]);
    // Walang student na tugma: ang mga row na tina-type lang ang natitira
    const empty = shownWith("C226", "Male");
    expect(ids(empty)).toEqual([]);
    expect(groups(empty)).toEqual([["Armada Logics", "TYPED,ROW A"], ["Typed Company", "TYPED,ROW B"]]);
  });

  it("combines with Course, Company, Department and Status (AND)", () => {
    expect(ids(shownWith("C225", "", { filters: { section: "IT 4B" } }))).toEqual([4, 5, 10]);
    expect(ids(shownWith("", "Female", { filters: { company: "1" } }))).toEqual([1, 8, 10]);
    expect(ids(shownWith("C223-C224", "", { filters: { department: "10" } }))).toEqual([1, 2]);
    expect(ids(shownWith("", "Female", { filters: { status: "Deployed" } }))).toEqual([1, 8]);
    expect(ids(shownWith("C225", NONE, { filters: { company: "2", status: "Deployed" } }))).toEqual([5]);
  });

  it("hides a student no longer in the system while any filter is on", () => {
    expect(ids(visibleHte(report(), SOURCE))).toContain(11);
    expect(ids(shownWith("C225", ""))).not.toContain(11);
    expect(ids(shownWith("", "Male"))).not.toContain(11);
    expect(ids(visibleHte(report({ filters: { status: "Deployed" } }), SOURCE))).not.toContain(11);
  });

  it("keeps the typed rows under a student filter, numbered with the rest", () => {
    const shown = shownWith("C223-C224", "Female");
    expect(typedShown(shown)).toEqual(["TYPED,ROW A", "TYPED,ROW B"]);
    expect(groups(shown)).toEqual([
      ["Armada Logics", "ABAD,ANA", "TYPED,ROW A"],
      ["Bayan Systems", "CRUZ,CARLA M."],
      ["Typed Company", "TYPED,ROW B"],
    ]);
    // Tuloy-tuloy ang bilang sa lahat ng company at nagsisimula sa 1
    const rows = hteExcel(shown, "T", FIXTURE_CONTEXT, "report").tables[0].rows;
    expect(rows.map((r) => ("cells" in r ? r.cells[0] : ""))).toEqual(["1", "2", "3", "4"]);
  });

  it("drops a company group the filter empties, and keeps department bullets from the saved group", () => {
    const shown = shownWith("C226", "");
    expect(groups(shown).map((g) => g[0])).toEqual(["Armada Logics", "Bayan Systems", "Typed Company"]);
    expect(shown.groups.find((g) => g.name === "No HTE yet")).toBeUndefined();
    // Ang mga department ay mula sa naka-save na grupo (hindi binibilang ulit ayon sa filter)
    expect(shown.groups[0].departments).toEqual(report().groups[0].departments);
  });

  it("sorts within each company after filtering, as before", () => {
    const shown = shownWith("", "Female", { studentSort: "desc" });
    expect(groups(shown)[0]).toEqual(["Armada Logics", "TYPED,ROW A", "JIMENEZ,JOY", "HERNANDEZ,HANA", "ABAD,ANA"]);
  });

  it.each(["report", "list"] as HteVariant[])("Excel (%s) follows the same shown rows", (variant) => {
    const shown = shownWith("", "Male");
    const rows = hteExcel(shown, "T", FIXTURE_CONTEXT, variant).tables[0].rows;
    expect(rows).toHaveLength(ids(shown).length + typedShown(shown).length);
  });
});

describe("the typed-rows notice (on screen only)", () => {
  const html = (subject: string, sex: string, count: number) =>
    renderToStaticMarkup(createElement(TypedRowsNotice, { value: { subject, sex }, count }));

  it("counts the real typed rows", () => {
    expect(typedRowCount(report())).toBe(2);
    expect(typedRowCount(fixIds(buildHteContent(SOURCE)))).toBe(0);
  });

  it("shows the count only when a student filter is on and there are typed rows", () => {
    expect(html("C225", "", 2)).toContain("2 typed rows are not covered by the filter and are still shown.");
    expect(html("", NONE, 1)).toContain("1 typed row is not covered by the filter and is still shown.");
    expect(html("C225", "", 2)).toContain("print:hidden");
    expect(html("", "", 2)).toBe("");
    expect(html("C225", "Female", 0)).toBe("");
  });
});

describe("coverage and Clear filters", () => {
  it("counts students hidden by the new filters", () => {
    expect(hteCoverage(report(), SOURCE).hidden).toBe(0);
    expect(hteCoverage(report({ studentFilters: { subject: "C223-C224", sex: "" } }), SOURCE).hidden).toBe(7);
    expect(hteCoverage(report({ studentFilters: { subject: "", sex: "Female" }, filters: { company: "1" } }), SOURCE).hidden).toBe(7);
  });

  it("Clear filters and the section's Reset clear the new filters too", () => {
    const e = src("components/reports/HteEditor.tsx");
    expect(e).toContain('const clearFilters = (cur: HteContent) => withStudentFilters({ ...cur, filters: {} }, { subject: "", sex: "" });');
    expect(e).toContain('onClearFilters: () => mutate(clearFilters, "filters"),');
    expect(e).toContain('<SettingsSection title="Data and filters" onReset={() => mutate(clearFilters)}>');
  });
});

describe("saved with the report", () => {
  it("keeps studentFilters when saved, reopened and duplicated (the server copies the content as is)", () => {
    const c = report({ studentFilters: { subject: "C225", sex: NONE } });
    expect(reopen(c).studentFilters).toEqual({ subject: "C225", sex: NONE });
    expect(reopen(reopen(c)).studentFilters).toEqual({ subject: "C225", sex: NONE });
  });

  it("an old report without the key shows everyone and reopens unchanged", () => {
    const old = report();
    expect("studentFilters" in reopen(old)).toBe(false);
    expect(visibleHte(reopen(old), SOURCE)).toEqual(reopen(old));
  });

  it("drops a broken value", () => {
    for (const bad of ["C225", null, 5, [], true]) {
      expect("studentFilters" in reopen({ ...report(), studentFilters: bad as never })).toBe(false);
    }
    expect(reopen({ ...report(), studentFilters: { subject: 3 } as never }).studentFilters).toEqual({ subject: "", sex: "" });
  });

  it("choosing All for both removes the key", () => {
    const c = report();
    const off = withStudentFilters(withStudentFilters(c, { subject: "C225", sex: "" }), NO_FILTERS);
    expect(JSON.stringify(off)).toBe(JSON.stringify(c));
  });
});

describe("with no student filter, every output is exactly as before", () => {
  const variants = (): Record<string, HteContent> => {
    const typed = report();
    const base = fixIds(parseHteContent(JSON.parse(JSON.stringify(buildHteContent(SAVED_SOURCE))))!);
    return {
      plain: base,
      typed,
      leftOut: { ...base, groups: base.groups.map((g) => ({ ...g, students: g.students.filter((s) => s.studentId !== 4) })), leftOut: [4] },
      section: { ...typed, filters: { section: "IT 4B" } },
      company: { ...typed, filters: { company: "1" } },
      department: { ...base, filters: { department: "10" } },
      status: { ...base, filters: { status: "Deployed" } },
      combined: { ...typed, filters: { company: "2", status: "Deployed" } },
      empty: { ...base, filters: { status: "Nothing like this" } },
      sortAsc: { ...typed, studentSort: "asc" },
      sortDesc: { ...typed, studentSort: "desc", filters: { section: "IT 4A" } },
      deptColumn: { ...typed, columns: ["company", "name", "program", "gender", "period", "department"] },
      deptColumnOff: { ...typed, columns: ["company", "name", "gender"] },
      noNumbers: { ...typed, display: { ...typed.display!, rowNumbers: false, striped: true } },
    };
  };

  it("matches the groupings recorded at HEAD", () => {
    const v = variants();
    expect(groups(visibleHte(v.typed, SOURCE))).toEqual([
      ["Armada Logics", "ABAD,ANA", "BAUTISTA,BEN", "HERNANDEZ,HANA", "JIMENEZ,JOY", "TYPED,ROW A"],
      ["Bayan Systems", "CRUZ,CARLA M.", "ESTRADA,ELLA", "IGNACIO,IVAN M.", "KALAW,KEN"],
      ["No HTE yet", "DELA CRUZ,DAN", "FERNANDEZ,FE M.", "GARCIA,GIO"],
      ["Typed Company", "TYPED,ROW B"],
    ]);
    expect(groups(visibleHte(v.combined, SOURCE))).toEqual([["Armada Logics", "TYPED,ROW A"], ["Bayan Systems", "ESTRADA,ELLA"], ["Typed Company", "TYPED,ROW B"]]);
    expect(groups(visibleHte(v.sortDesc, SOURCE))).toEqual([
      ["Armada Logics", "TYPED,ROW A", "BAUTISTA,BEN", "ABAD,ANA"], ["Bayan Systems", "CRUZ,CARLA M."], ["Typed Company", "TYPED,ROW B"],
    ]);
  });

  it.each(["report", "list"] as HteVariant[])("%s: shown content, coverage and Excel are the same with All chosen explicitly", (variant) => {
    for (const [name, c] of Object.entries(variants())) {
      const all = { ...c, studentFilters: { subject: "", sex: "" } };
      const a = visibleHte(c, SOURCE);
      const b = visibleHte(all, SOURCE);
      const { studentFilters: _sf, ...bWithoutKey } = b;
      void _sf;
      expect(JSON.stringify(bWithoutKey), `${variant}/${name}`).toBe(JSON.stringify(a));
      expect(JSON.stringify(hteExcel(b, "T", FIXTURE_CONTEXT, variant)), `${variant}/${name}`).toBe(JSON.stringify(hteExcel(a, "T", FIXTURE_CONTEXT, variant)));
      expect(hteCoverage(all, SOURCE), `${variant}/${name}`).toEqual(hteCoverage(c, SOURCE));
      // Walang filter at manual ang ayos: ang mismong content ang ibinabalik (gaya ng dati)
      if (!Object.values(c.filters ?? {}).some(Boolean) && (c.studentSort ?? "manual") === "manual") expect(a).toBe(c);
    }
  });
});

describe("wiring", () => {
  it("HteEditor has the controls, the Annex D help text, the chip and the notice in the sidebar and the preview", () => {
    const e = src("components/reports/HteEditor.tsx");
    expect(e).toContain("<ReportStudentFilters");
    expect(e).toContain("hint=\"These two use each student's current record in the system. Text typed into this report, and changes not yet saved to the database, don't change who is shown.\"");
    expect(e).toContain("filterNote={<ReportFilterChip value={studentFilters}");
    expect(e.match(/<TypedRowsNotice value=\{studentFilters\} count=\{typedRows\} \/>/g)?.length).toBe(2);
    expect(e.match(/<ReportFilterChip value=\{studentFilters\}/g)?.length).toBe(2);
    expect(e).toContain("const typedRows = typedRowCount(c);");
  });

  it("the lists keep their help text", () => {
    expect(src("components/reports/ReportStudentFilters.tsx")).toContain(
      "const LIST_HINT = \"These two use each student's current record. Editing a Subject code or Sex at birth cell in this report doesn't change who is shown.\";",
    );
    expect(src("components/reports/ListBuilder.tsx")).not.toMatch(/<ReportStudentFilters[^>]*hint=/s);
  });

  // Ang linya ng filter sa papel at Excel ay mula sa commit 3 (reportFilterLine.test.ts)
  it("the on-screen chip and notice are not on the paper or in Excel, and Annex C is untouched", () => {
    expect(src("components/reports/HteSheet.tsx")).not.toMatch(/studentFilters|ReportFilterChip|TypedRowsNotice|typedRow/);
    expect(src("lib/reportExcel.ts")).not.toMatch(/studentFilters|typedRow|Filtered/);
    for (const f of ["components/reports/AnnualEditor.tsx", "components/reports/AnnualSheet.tsx", "lib/annualReport.ts"]) {
      expect(src(f), f).not.toMatch(/studentFilters|ReportStudentFilters|reportStudentFilters/);
    }
  });
});
