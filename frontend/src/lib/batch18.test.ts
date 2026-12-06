import { describe, expect, it } from "vitest";
import type { StudentRow } from "@/types/students";
import {
  STUDENT_COLUMNS, STUDENT_DEFAULT_HIDDEN, STUDENT_DEFAULT_SORT, STUDENT_LOCKED, studentSettingsColumns,
} from "@/components/students/listColumns";
import { cardColumns, cellText, exportBody, matchesSearch, mergeRow, sortStudents, visibleColumns } from "@/lib/studentsList";
import { revealOnce } from "@/lib/columnReveal";
import { departmentFilterLabel } from "@/lib/companyInfoView";
import { COMPANY_INFO_COLUMNS, DEFAULT_HIDDEN, DEFAULT_SORT } from "@/components/company-info/columns";

/**
 * Batch 18: magkahiwalay na Company at Department sa Company information; Advanced settings ng Students list.
 * Gawa-gawang datos lang.
 */
function row(p: Partial<StudentRow> & { id: number; lastname: string }): StudentRow {
  return {
    studentNumber: `2099-${String(p.id).padStart(5, "0")}`, firstname: "Ana", middleInitial: null, gender: "Female",
    year: "4th Year", contact: null, email: null, birthday: null, address: null, subjectCode: "BSIT", status: "Approved",
    archived: false, companyName: null, departmentName: null, registered: true, accountState: "REGISTERED",
    ...p,
  };
}

const java = import.meta.glob<string>(
  ["../../../backend/src/main/java/com/iodev/practicum/service/StudentListExportService.java"],
  { query: "?raw", import: "default", eager: true },
);
const server = Object.values(java)[0] ?? "";

describe("Batch 18: Company information columns", () => {
  it("shows Department by default, right after Company name, and sorts by Company then Department", () => {
    const keys = COMPANY_INFO_COLUMNS.map((c) => c.key);
    expect(keys.indexOf("department")).toBe(keys.indexOf("company") + 1);
    expect(DEFAULT_HIDDEN).not.toContain("department");
    expect(DEFAULT_SORT).toEqual([{ field: "company", desc: false }, { field: "department", desc: false }]);
  });

  it("reveals Department once, then respects hiding it again", () => {
    const first = revealOnce(new Set(["department", "status"]), false, ["department"]);
    expect([...first.hidden]).toEqual(["status"]);
    expect(first.changed).toBe(true);
    // Itinago ulit ng coordinator: hindi na ibinabalik
    const again = revealOnce(new Set(["department"]), true, ["department"]);
    expect(again.changed).toBe(false);
    expect(again.hidden.has("department")).toBe(true);
    expect(revealOnce(new Set(["status"]), false, ["department"]).changed).toBe(false);
  });

  it("labels departments with their company when no company is chosen", () => {
    const companies = [{ id: 1, name: "Acme" }];
    expect(departmentFilterLabel({ id: 5, companyId: 1, name: "IT" }, companies, false)).toBe("IT (Acme)");
    expect(departmentFilterLabel({ id: 5, companyId: 1, name: "IT" }, companies, true)).toBe("IT");
    expect(departmentFilterLabel({ id: 0, companyId: null, name: "No department yet" }, companies, false)).toBe("No department yet");
  });
});

describe("Batch 18: Students list column state", () => {
  it("defaults to the columns the list showed before", () => {
    const shown = visibleColumns(new Set(STUDENT_DEFAULT_HIDDEN));
    expect(shown).toEqual(["num", "studentNumber", "lastname", "firstname", "middleInitial", "gender", "course",
      "ojtSubjectCode", "year", "company", "department", "status", "account"]);
  });

  it("never hides Student ID or Name, and ignores unknown keys", () => {
    const shown = visibleColumns(new Set(["studentNumber", "lastname", "firstname", "gender", "nope"]));
    expect(shown).toContain("studentNumber");
    expect(shown).toContain("lastname");
    expect(shown).toContain("firstname");
    expect(shown).not.toContain("gender");
    expect(STUDENT_LOCKED).toEqual(["studentNumber", "lastname", "firstname"]);
    expect(studentSettingsColumns().filter((c) => c.locked).map((c) => c.key)).toEqual(STUDENT_LOCKED);
  });

  it("uses the same column keys as the server export", () => {
    for (const c of STUDENT_COLUMNS) expect(server).toContain(`COLUMNS.put("${c.key}"`);
  });
});

describe("Batch 18: Students list sort and search", () => {
  const rows = [
    row({ id: 1, lastname: "Reyes", companyName: "Acme", departmentName: "IT", requiredHours: 486, startDate: "2099-06-10" }),
    row({ id: 2, lastname: "Abad", companyName: null, requiredHours: null, startDate: null }),
    row({ id: 3, lastname: "Cruz", firstname: "Ben", companyName: "Bayan", departmentName: null, requiredHours: 300,
      startDate: "2099-06-01" }),
    row({ id: 4, lastname: "Cruz", firstname: "Ana", companyName: "Acme", departmentName: "No department yet",
      requiredHours: 600, startDate: "2099-07-01" }),
  ];

  it("keeps today's order by default (last name, then first name)", () => {
    expect(sortStudents(rows, STUDENT_DEFAULT_SORT).map((r) => r.id)).toEqual([2, 4, 3, 1]);
  });

  it("sorts numbers and dates, with empty cells last in both directions", () => {
    expect(sortStudents(rows, [{ field: "requiredHours", desc: false }]).map((r) => r.id)).toEqual([3, 1, 4, 2]);
    expect(sortStudents(rows, [{ field: "requiredHours", desc: true }]).map((r) => r.id)).toEqual([4, 1, 3, 2]);
    expect(sortStudents(rows, [{ field: "startDate", desc: false }]).map((r) => r.id)).toEqual([3, 1, 4, 2]);
    expect(sortStudents(rows, [{ field: "company", desc: false }, { field: "department", desc: false }]).map((r) => r.id))
      .toEqual([1, 4, 3, 2]);
  });

  it("searches the old fields always and the shown text columns only when shown", () => {
    expect(matchesSearch(rows[0], "acme", [])).toBe(true);
    expect(matchesSearch(rows[0], "it", ["department"])).toBe(true);
    expect(matchesSearch(rows[0], "female", [])).toBe(false);
    expect(matchesSearch(rows[0], "female", ["gender"])).toBe(true);
  });

  it("shows — for company only and the company alone", () => {
    expect(cellText(rows[2], "department")).toBe("");
    expect(cellText(rows[0], "department")).toBe("IT");
    expect(cellText(rows[1], "company")).toBe("");
  });
});

describe("Batch 18: phone card and export", () => {
  it("picks the first three chosen columns that are not already on the card", () => {
    expect(cardColumns(new Set(STUDENT_DEFAULT_HIDDEN))).toEqual(["gender", "ojtSubjectCode", "year"]);
    const hidden = new Set(STUDENT_DEFAULT_HIDDEN.filter((k) => k !== "email"));
    hidden.add("gender");
    expect(cardColumns(hidden)).toEqual(["ojtSubjectCode", "year", "email"]);
  });

  it("sends the filtered ids in screen order and the shown columns", () => {
    const sorted = sortStudents([row({ id: 9, lastname: "Zed" }), row({ id: 7, lastname: "Ang" })], STUDENT_DEFAULT_SORT);
    expect(exportBody(1, sorted, ["studentNumber", "lastname", "company"], false, "csv"))
      .toEqual({ semesterId: 1, ids: [7, 9], columns: ["studentNumber", "lastname", "company"], format: "csv" });
    expect(exportBody(1, sorted, ["studentNumber"], true, "csv").columns).toEqual(["all"]);
  });

  it("keeps requirements when an edit returns a row without them", () => {
    const old = row({ id: 1, lastname: "Reyes", requirementsDone: 3, requirementsTotal: 5 });
    const merged = mergeRow(old, row({ id: 1, lastname: "Reyes-Cruz", requirementsDone: null, requirementsTotal: null }));
    expect(merged.lastname).toBe("Reyes-Cruz");
    expect(merged.requirementsTotal).toBe(5);
  });
});
