import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import ExcelJS from "exceljs";
import { describe, expect, it } from "vitest";
import { buildHteContent, parseHteContent, typedRowCount, visibleHte } from "@/lib/hteReport";
import { buildListContent, NONE, templateFilters } from "@/lib/listTemplates";
import { listLayout } from "@/lib/listLayout";
import { buildExcel, hteExcel, listExcel, type ExcelDocument } from "@/lib/reportExcel";
import { hteFilterLine, listFilterLine, typedRowsSentence } from "@/lib/reportFilterLine";
import { fixtureSource, FIXTURE_CONTEXT, FIXTURE_SPECS } from "@/lib/reportListsFixture";
import { liveStudents } from "@/lib/reportStudentFilters";
import type { HteContent, HteStudent, HteVariant, ListContent, ListTemplate } from "@/types/reports";

// Commit 3 ng mga filter ng Reports: ang mga filter na naka-on ay nakapi-print bilang isang linya (papel, PDF, Excel)

// Walang canvas sa node: tantiyang lapad ang ginagamit ng listLayout
(globalThis as unknown as { document: unknown }).document = { createElement: () => ({ getContext: () => null }) };

// CRLF sa checkout sa Windows (core.autocrlf): ang mga pagsusuri ng teksto ay laging may "\n"
const src = (p: string) => readFileSync(resolve(__dirname, "..", p), "utf8").replace(/\r\n/g, "\n");
const SOURCE = fixtureSource();
const LIVE = liveStudents(SOURCE);
const LISTS: ListTemplate[] = ["list-students", "list-per-hte", "list-deployment", "list-requirements", "list-dtr", "list-evaluation"];

const list = (t: ListTemplate, patch: Partial<ListContent> = {}): ListContent => {
  const c = buildListContent(t, SOURCE);
  c.generatedAt = 0;
  return { ...c, ...patch };
};

/** Mga cell sa itaas ng .xlsx (hanggang sa unang blangkong row) */
async function headerCells(doc: ExcelDocument): Promise<string[]> {
  const book = new ExcelJS.Workbook();
  await book.xlsx.load(await buildExcel(doc, ExcelJS) as unknown as ArrayBuffer);
  const out: string[] = [];
  const ws = book.worksheets[0];
  for (let n = 1; n <= ws.rowCount; n++) {
    const v = ws.getRow(n).getCell(1).value;
    if (v === null || v === undefined || v === "") break;
    out.push(String(v).startsWith("Date generated:") ? "Date generated: X" : String(v));
  }
  return out;
}

describe("printable lists: the line text", () => {
  it.each(LISTS)("%s: nothing with no filter, or with All chosen explicitly", (t) => {
    expect(listFilterLine(list(t))).toBe("");
    expect(listFilterLine(list(t, { studentFilters: { subject: "", sex: "" }, filters: { status: "", company: "" } }))).toBe("");
  });

  it.each(LISTS)("%s: every filter of the template, in sidebar order, after Subject code and Sex at birth", (t) => {
    const keys = templateFilters(t).map((col) => col.key);
    const filters = Object.fromEntries(keys.map((k) => [k, `v-${k}`]));
    const line = listFilterLine(list(t, { filters, studentFilters: { subject: "C225", sex: "Female" } }));
    const label: Record<string, string> = {
      section: "Course", company: "Company", status: "Status", deployment: "Deployment", requirement: "Requirement",
      result: "Result", midterm: "Midterm", final: "Final",
    };
    expect(line).toBe(["Subject code: C225", "Sex at birth: Female", ...keys.map((k) => `${label[k]}: v-${k}`)].join(" · "));
  });

  it("the wording of each kind", () => {
    expect(listFilterLine(list("list-students", { filters: { section: "IT 4A" } }))).toBe("Course: IT 4A");
    expect(listFilterLine(list("list-students", { filters: { company: NONE } }))).toBe("Company: None");
    expect(listFilterLine(list("list-deployment", { filters: { deployment: "Deployed" } }))).toBe("Deployment: Deployed");
    expect(listFilterLine(list("list-requirements", { filters: { requirement: "Resume", result: "Missing" } })))
      .toBe("Requirement: Resume · Result: Missing");
    expect(listFilterLine(list("list-evaluation", { filters: { midterm: "Done", final: NONE } }))).toBe("Midterm: Done · Final: None");
    expect(listFilterLine(list("list-dtr", { studentFilters: { subject: NONE, sex: "" } }))).toBe("No subject code");
    expect(listFilterLine(list("list-dtr", { studentFilters: { subject: "", sex: NONE } }))).toBe("Sex at birth not set");
    expect(listFilterLine(list("list-per-hte", { studentFilters: { subject: "C223-C224", sex: "Female" }, filters: { company: "Bayan Systems" } })))
      .toBe("Subject code: C223-C224 · Sex at birth: Female · Company: Bayan Systems");
  });

  it("group by, sort and columns are not filters", () => {
    expect(listFilterLine(list("list-students", { groupBy: "company", sort: { key: "name", dir: "desc" }, columns: ["name"] }))).toBe("");
  });
});

describe("Annex D: the line text", () => {
  const GONE = { id: 11, last: "Kalaw", first: "Ken", sex: "Male", subject: "C225", course: "IT 4B", status: "Deployed", company: 2 };
  const typedRow = (id: string): HteStudent => ({ id, studentId: null, name: `TYPED ${id}`, program: "", gender: "", period: "", department: "" });
  const report = (typed: number, patch: Partial<HteContent> = {}): HteContent => {
    const base = parseHteContent(JSON.parse(JSON.stringify(buildHteContent(fixtureSource([...FIXTURE_SPECS, GONE])))))!;
    const extra = Array.from({ length: typed }, (_, i) => typedRow(`t${i}`));
    return { ...base, groups: [{ ...base.groups[0], students: [...base.groups[0].students, ...extra] }, ...base.groups.slice(1)], ...patch };
  };

  it("nothing with no filter, or with All chosen explicitly", () => {
    expect(hteFilterLine(report(2), SOURCE)).toBe("");
    expect(hteFilterLine(report(2, { studentFilters: { subject: "", sex: "" }, filters: { status: "" } }), SOURCE)).toBe("");
  });

  it("each filter kind, with company and department names from the system", () => {
    expect(hteFilterLine(report(0, { filters: { section: "IT 4B" } }), SOURCE)).toBe("Course: IT 4B");
    expect(hteFilterLine(report(0, { filters: { company: "1" } }), SOURCE)).toBe("Company: Armada Logics");
    expect(hteFilterLine(report(0, { filters: { department: "10" } }), SOURCE)).toBe("Department: Armada Logics – IT");
    expect(hteFilterLine(report(0, { filters: { status: "Deployed" } }), SOURCE)).toBe("Status: Deployed");
    expect(hteFilterLine(report(0, { filters: { status: "Deployed", section: "IT 4A", company: "2", department: "20" } }), SOURCE))
      .toBe("Course: IT 4A · Company: Bayan Systems · Department: Bayan Systems – N/A · Status: Deployed");
    expect(hteFilterLine(report(0, { studentFilters: { subject: "C225", sex: "Male" }, filters: { company: "2" } }), SOURCE))
      .toBe("Subject code: C225 · Sex at birth: Male · Company: Bayan Systems");
    // Company na wala na sa datos: ang naka-save na halaga
    expect(hteFilterLine(report(0, { filters: { company: "99" } }), SOURCE)).toBe("Company: 99");
  });

  it("the typed-rows sentence: 0, 1, 2, and only with a student filter", () => {
    const f = { subject: "C223-C224", sex: "" };
    expect(typedRowsSentence(0)).toBe("");
    expect(hteFilterLine(report(0, { studentFilters: f }), SOURCE)).toBe("Subject code: C223-C224");
    expect(hteFilterLine(report(1, { studentFilters: f }), SOURCE))
      .toBe("Subject code: C223-C224. Includes 1 typed row not covered by these filters.");
    expect(hteFilterLine(report(2, { studentFilters: f }), SOURCE))
      .toBe("Subject code: C223-C224. Includes 2 typed rows not covered by these filters.");
    // Walang filter ng student: walang pangungusap (ang Course ay para sa mga student mula sa system din, gaya ng dati)
    expect(hteFilterLine(report(2, { filters: { section: "IT 4B" } }), SOURCE)).toBe("Course: IT 4B");
    expect(typedRowCount(report(2))).toBe(2);
  });

  it.each(["report", "list"] as HteVariant[])("%s: Excel gets the line after Semester, and nothing without a filter", async (variant) => {
    const c = report(2, { studentFilters: { subject: "", sex: "Female" }, filters: { company: "1" } });
    const line = hteFilterLine(c, SOURCE);
    const doc = hteExcel(visibleHte(c, SOURCE), "Title", FIXTURE_CONTEXT, variant, line);
    expect(doc.filterLine).toBe("Sex at birth: Female · Company: Armada Logics. Includes 2 typed rows not covered by these filters.");
    expect(await headerCells(doc)).toEqual([
      "Title", "College: CITE", "Program: BS Information Technology", "Semester: 1st Semester 2026-2027",
      "Filters: Sex at birth: Female · Company: Armada Logics. Includes 2 typed rows not covered by these filters.",
      "Date generated: X",
    ]);
    const plain = hteExcel(visibleHte(report(2), SOURCE), "Title", FIXTURE_CONTEXT, variant, hteFilterLine(report(2), SOURCE));
    expect("filterLine" in plain).toBe(false);
    expect(JSON.stringify(plain)).toBe(JSON.stringify(hteExcel(visibleHte(report(2), SOURCE), "Title", FIXTURE_CONTEXT, variant)));
  });
});

describe("Excel for the lists", () => {
  it.each(LISTS)("%s: the Filters line after Semester; none without a filter", async (t) => {
    const c = list(t, { studentFilters: { subject: "C223-C224", sex: "" }, filters: { status: "Deployed" } });
    const doc = listExcel(c, "Title", FIXTURE_CONTEXT, LIVE);
    expect(doc.filterLine).toBe("Subject code: C223-C224 · Status: Deployed");
    const head = await headerCells(doc);
    expect(head.indexOf("Filters: Subject code: C223-C224 · Status: Deployed")).toBe(head.indexOf("Semester: 1st Semester 2026-2027") + 1);
    const plain = listExcel(list(t), "Title", FIXTURE_CONTEXT, LIVE);
    expect("filterLine" in plain).toBe(false);
    expect(await headerCells(plain)).toEqual([
      "Title", "College: CITE", "Program: BS Information Technology", "Semester: 1st Semester 2026-2027", "Date generated: X",
    ]);
  });

  it("the layout of the columns doesn't depend on the line", () => {
    const c = list("list-students", { filters: { section: "IT 4A" } });
    expect(listLayout({ ...c, studentFilters: { subject: "C225", sex: "Female" } }, LIVE))
      .toEqual(listLayout({ ...c, studentFilters: { subject: "C225", sex: "Female" }, subtitle: "x" }, LIVE));
  });
});

describe("on the paper", () => {
  const listSheet = src("components/reports/ListSheet.tsx");
  const hteSheet = src("components/reports/HteSheet.tsx");
  const pages = src("components/reports/ReportPages.tsx");

  it("the list sheet prints the line in the title block, after the program line and before the header text", () => {
    const block = listSheet.slice(listSheet.indexOf("const titleBlock = ("), listSheet.indexOf("const footer ="));
    const program = block.indexOf("context.programName &&");
    const line = block.indexOf("{filterLine && <div data-filter-line");
    const header = block.indexOf("c.headerText.trim() &&");
    expect(program).toBeGreaterThan(0);
    expect(line).toBeGreaterThan(program);
    expect(header).toBeGreaterThan(line);
    expect(listSheet).toContain("const filterLine = listFilterLine(c);");
    expect(listSheet).toContain("{FILTER_LINE_LABEL}: {filterLine}");
  });

  it("Annex D prints it after the semester line and subtitle, outside the HEI / ADDRESS / DEGREE PROGRAM block", () => {
    const block = hteSheet.slice(hteSheet.indexOf("const titleBlock = (tx: TextRenderer) => ("), hteSheet.indexOf("const colgroup = ("));
    const subtitle = block.indexOf("content.subtitle?.trim() &&");
    const line = block.indexOf("{filterLine && <div data-filter-line");
    const hei = block.indexOf('["HEI", "h:hei"');
    expect(subtitle).toBeGreaterThan(0);
    expect(line).toBeGreaterThan(subtitle);
    expect(hei).toBeGreaterThan(line);
    expect(hteSheet).toContain("{FILTER_LINE_LABEL}: {filterLine}");
  });

  it("the line is in the title block only: not in the table, not repeated on later pages, and measured for paging", () => {
    // Ang title ay nasa unang pahina lang at sinusukat (measureTitle) bago hatiin ang mga pahina
    expect(pages).toContain("{i === 0 && title}");
    expect(pages).toContain('<div data-m="title" style={{ display: "flow-root" }}>{measureTitle}</div>');
    expect(pages).toContain("firstAvailable: body - measure.title - measure.thead,");
    for (const sheet of [listSheet, hteSheet]) {
      expect(sheet).toMatch(/title=\{titleBlock(\(text\))?\}/);
      expect(sheet).toMatch(/measureTitle=\{titleBlock(\(plainText\))?\}/);
      expect(sheet.match(/data-filter-line/g)?.length).toBe(1);
      // Ang sukat ay inuulit kapag nagbago ang linya
      expect(sheet).toContain("...(filterLine ? [filterLine] : [])])");
    }
    const listBody = listSheet.slice(listSheet.indexOf("const renderUnit"), listSheet.indexOf("return (\n    <ReportPages"));
    expect(listBody).not.toContain("filterLine");
  });

  it("Annex D: an empty result under a filter says so, as the lists do; an empty report with no filter is as before", () => {
    expect(hteSheet).toContain('const noMatch = filterLine !== "" && !units.some((u) => u.student >= 0);');
    expect(hteSheet).toContain('{noMatch && <div style={{ marginTop: 16, textAlign: "center", fontStyle: "italic" }}>No records match these filters.</div>}');
  });

  it("the editor passes the same line to the sheet (screen, print, PDF) and to Excel", () => {
    const e = src("components/reports/HteEditor.tsx");
    expect(e).toContain("const filterLine = hteFilterLine(c, source);");
    expect(e.match(/filterLine=\{filterLine\}/g)?.length).toBe(2);
    expect(e).toContain("hteExcel(shownContent, title || meta.title, ctx, variant, filterLine)");
    // PDF: mula sa mismong mga pahina ng print root (iisang DOM sa Print)
    const dialog = src("components/reports/ReportPreviewDialog.tsx");
    expect(dialog).toContain('{renderSheet("print")}');
    expect(src("lib/paperExport.ts")).toContain("const pages = Array.from(root.querySelectorAll<HTMLElement>(`.${spec.pageClass}`));");
  });

  it("Annex C, signatories, letterhead and header text are untouched", () => {
    for (const f of ["components/reports/AnnualSheet.tsx", "components/reports/AnnualEditor.tsx", "lib/annualReport.ts",
      "components/reports/SignatoriesSheet.tsx", "components/reports/Letterhead.tsx", "components/reports/ReportPages.tsx"]) {
      expect(src(f), f).not.toMatch(/filterLine|reportFilterLine/);
    }
    expect(src("lib/reportExcel.ts")).toMatch(/\["Semester", ctx\.semesterName\],\n\s+\/\/ [^\n]*\n\s+\["Filters", doc\.filterLine\],\n\s+\["Date generated"/);
  });
});
