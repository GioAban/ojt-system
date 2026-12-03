import { describe, expect, it } from "vitest";
import { addMissingStudents, addBackLeftOut, leaveOut, parseHteContent } from "@/lib/hteReport";
import { parseListContent } from "@/lib/listTemplates";
import { buildReportContent } from "@/lib/reportCatalog";
import { addMissingRows, hteCoverage, listCoverage, updateChangedRows } from "@/lib/reportCoverage";
import type { HteContent, ListContent, ListStudent, ListTemplate, ReportSource, ReportStudent, ReportType } from "@/types/reports";

// Batch 15: ang student na idinagdag pagkatapos ma-save ang report ay dapat makita (hindi tahimik na nawawala)

const CONTEXT = {
  semesterId: 8, semesterName: "1st Semester 2026-2027", term: "1st Semester", schoolYear: "2026-2027",
  hei: "Urdaneta City University", address: "Urdaneta City", collegeName: "CITE", collegeAbbreviation: "CITE",
  collegeLogoPath: "", programName: "BS Information Technology", programAbbreviation: "BSIT",
  defaults: {
    prepared: { name: "A", title: "OJT Coordinator" }, programHead: { name: "B", title: "Program Head" },
    dean: { name: "C", title: "Dean" }, chair: { name: "D", title: "Chair" },
  },
  savedSignatories: null,
};

function student(id: number, lastname: string, companyId: number | null, status = "Approved"): ReportStudent {
  return {
    id, lastname, firstname: "Ana", middleInitial: "", program: "BSIT", year: "4th Year", gender: "Female", status,
    startDate: "", endDate: "", departmentId: companyId === null ? null : companyId * 10, companyId,
  };
}

function extra(id: number): ListStudent {
  return {
    id, studentNumber: `S-${id}`, subjectCode: "C001", renderedHours: 0, requiredHours: 300,
    midtermStatus: "ASSIGNED", midtermOpen: false, midtermStarted: false, midtermScore: null,
    finalStatus: "ASSIGNED", finalOpen: false, finalStarted: false, finalScore: null,
    requirementStatuses: {},
  };
}

function source(students: ReportStudent[]): ReportSource {
  return {
    context: CONTEXT,
    data: {
      students,
      companies: [{ id: 1, name: "Armada Logics", address: "La Union" }],
      departments: [{ id: 10, companyId: 1, name: "IT", supervisor: "", supervisorPosition: "", slots: 5, students: 0 }],
      archivedCount: 1,
    },
    lists: {
      requirements: [{ id: 501, title: "Resume", type: "initial" }],
      students: students.map((s) => extra(s.id)),
    },
  };
}

const BEFORE = source([student(1, "Bautista", 1, "Deployed"), student(2, "Cruz", null)]);
// Idinagdag sa "+ Add student" pagkatapos ma-save: walang company pa
const NEW = student(3, "Abad", null, "For Approval");
const AFTER = source([...BEFORE.data.students, NEW]);

const LISTS: ListTemplate[] = ["list-students", "list-per-hte", "list-deployment", "list-requirements", "list-dtr", "list-evaluation"];

/** Gaya ng pag-save at pagbukas ulit: JSON at ang parse ng editor */
function saved(type: ReportType) {
  const raw = JSON.parse(JSON.stringify(buildReportContent(type, BEFORE)));
  return raw;
}

describe("a student added after a report was saved", () => {
  it.each(["hte-report", "hte-list"] as const)("is flagged on %s (Annex D)", (type) => {
    const c = parseHteContent(saved(type))!;
    expect(hteCoverage(c, BEFORE).added).toEqual([]);
    const cov = hteCoverage(c, AFTER);
    expect(cov.added.map((p) => p.id)).toEqual([3]);
    expect(cov.added[0].name).toContain("Abad");
    expect(cov.total).toBe(3);
  });

  it.each(LISTS)("is flagged on %s", (type) => {
    const c = parseListContent(saved(type))!;
    expect(listCoverage(c, BEFORE).added).toEqual([]);
    expect(listCoverage(c, AFTER).added.map((p) => p.id)).toEqual([3]);
  });

  it("Annex D: Add them keeps report-only edits and puts a student without a company in No HTE yet", () => {
    const c = parseHteContent(saved("hte-report"))!;
    // Edit sa report lang: pinalitan ang pangalan ni Bautista
    const edited: HteContent = {
      ...c,
      groups: c.groups.map((g) => ({ ...g, students: g.students.map((s) => (s.studentId === 1 ? { ...s, name: "EDITED NAME" } : s)) })),
    };
    const next = addMissingStudents(edited, AFTER);
    const all = next.groups.flatMap((g) => g.students);
    expect(all.find((s) => s.studentId === 1)?.name).toBe("EDITED NAME");
    const noHte = next.groups.find((g) => g.noHte)!;
    expect(noHte.students.map((s) => s.studentId)).toEqual([2, 3]);
    expect(next.groups[next.groups.length - 1].noHte).toBe(true);
    expect(hteCoverage(next, AFTER).added).toEqual([]);
  });

  it("Annex D: a student without a company is in No HTE yet from the start", () => {
    const c = parseHteContent(saved("hte-report"))!;
    const noHte = c.groups.find((g) => g.noHte)!;
    expect(noHte.students.map((s) => s.studentId)).toEqual([2]);
    expect(noHte.name).toBe("No HTE yet");
  });

  it("Annex D: a student deleted from the report on purpose is not flagged as new, and can be added back", () => {
    const c = parseHteContent(saved("hte-report"))!;
    const without = leaveOut({ ...c, groups: c.groups.map((g) => ({ ...g, students: g.students.filter((s) => s.studentId !== 2) })) }, [2]);
    const reopened = parseHteContent(JSON.parse(JSON.stringify(without)))!;
    const cov = hteCoverage(reopened, AFTER);
    expect(cov.added.map((p) => p.id)).toEqual([3]);
    expect(cov.leftOut.map((p) => p.id)).toEqual([2]);
    // Add them: ang bago lang, hindi ang sadyang inalis
    const added = addMissingStudents(reopened, AFTER);
    expect(added.groups.flatMap((g) => g.students).some((s) => s.studentId === 2)).toBe(false);
    const back = addBackLeftOut(added, AFTER);
    expect(back.groups.flatMap((g) => g.students).some((s) => s.studentId === 2)).toBe(true);
    expect(back.leftOut).toEqual([]);
  });

  it.each(LISTS)("%s: Add them keeps report-only edits", (type) => {
    const c = parseListContent(saved(type))!;
    const firstRow = c.rows[0];
    const edited: ListContent = { ...c, overrides: { [firstRow.id]: { name: "EDITED NAME" } } };
    const next = addMissingRows(edited, AFTER);
    expect(next.overrides).toEqual({ [firstRow.id]: { name: "EDITED NAME" } });
    expect(next.rows.some((r) => r.refs?.studentId === 3)).toBe(true);
    expect(next.rows.length).toBeGreaterThan(c.rows.length);
    expect(listCoverage(next, AFTER).added).toEqual([]);
  });

  it("lists say which students are no longer in the source, and Update keeps edits", () => {
    const c = parseListContent(saved("list-students"))!;
    // Si Cruz ay na-archive; si Bautista ay naging Completed
    const later = source([{ ...student(1, "Bautista", 1, "Completed") }]);
    const edited: ListContent = { ...c, overrides: { "1": { company: "Edited company" } } };
    const cov = listCoverage(edited, later);
    expect(cov.gone.map((p) => p.id)).toEqual([2]);
    expect(cov.changedRows).toBe(1);
    const updated = updateChangedRows(edited, later);
    expect(updated.rows.find((r) => r.id === "1")?.cells.status).toBe("Completed");
    expect(updated.overrides).toEqual({ "1": { company: "Edited company" } });
    // Ang row ni Cruz ay naiiwan (Regenerate from scratch lang ang nag-aalis)
    expect(updated.rows.some((r) => r.id === "2")).toBe(true);
  });

  it("counts students hidden by the filters", () => {
    const c = parseListContent(saved("list-students"))!;
    const filtered: ListContent = { ...c, filters: { status: "Deployed" } };
    expect(listCoverage(filtered, BEFORE).hidden).toBe(1);
    const hte = parseHteContent(saved("hte-report"))!;
    expect(hteCoverage({ ...hte, filters: { status: "Deployed" } }, BEFORE).hidden).toBe(1);
  });
});
