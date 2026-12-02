import { describe, expect, it } from "vitest";
import { annualCells, annualColumns, parseAnnualContent } from "@/lib/annualReport";
import { annualExcel } from "@/lib/reportExcel";
import type { ReportContext, SignatorySet } from "@/types/reports";

// Isang Annex C na na-save BAGO inalis ang "SUMMARY OF STUDENT INTERNS" (Batch 11)
const OLD_SAVED = {
  annexLabel: "ANNEX “C”",
  titleLines: ["ANNUAL REPORT ON THE", "STUDENT INTERNSHIP PROGRAM IN THE PHILIPPINES (SIPP)"],
  semesterLine: "AY First Semester 2025-2026",
  hei: "Urdaneta City University",
  address: "San Vicente West, Urdaneta City",
  degreeProgram: "Bachelor of Science in Information Technology",
  summary: [
    { id: "s1", key: "all", program: "BSIT", company: "", department: "", male: "10", female: "12", total: "22",
      deployed: "20", completed: "5", htes: "7", hours: "1234" },
  ],
  summaryColumns: ["program", "male", "female", "total", "deployed", "completed", "htes", "hours"],
  issues: [
    { id: "i1", issue: "Late DTR submissions", solution: "Weekly reminders", recommendation: "Keep reminders" },
    { id: "i2", issue: "", solution: "", recommendation: "" },
  ],
  issueColumns: ["issue", "solution", "recommendation"],
  settings: { orientation: "landscape" },
  pending: { "annual:sum:s1:male": { value: "11" } },
  subtitle: "Sample",
};

const PEOPLE = {
  prepared: { name: "Prepared", title: "OJT Coordinator" },
  programHead: { name: "Head", title: "Program Head" },
  dean: { name: "Dean", title: "Dean" },
  chair: { name: "Chair", title: "Chair" },
} as unknown as SignatorySet;

describe("old saved Annex C reports", () => {
  it("still open after the summary table was removed", () => {
    const c = parseAnnualContent(JSON.parse(JSON.stringify(OLD_SAVED)));
    expect(c).not.toBeNull();
    expect(c!.hei).toBe("Urdaneta City University");
    expect(c!.subtitle).toBe("Sample");
    expect(c!.issues.map((r) => r.issue)).toEqual(["Late DTR submissions", ""]);
    // Ang lumang buod ay hindi na dinadala (nawawala sa susunod na save)
    expect("summary" in c!).toBe(false);
    expect("summaryColumns" in c!).toBe(false);
    expect(annualColumns(c!).issues.map((col) => col.key)).toEqual(["issue", "solution", "recommendation"]);
  });

  it("has no summary cells or summary table in the editor and Excel", () => {
    const c = parseAnnualContent(OLD_SAVED)!;
    expect(annualCells(c, PEOPLE).some((cell) => cell.id.startsWith("sum:"))).toBe(false);
    const excel = annualExcel(c, "Annual Report", { semesterName: "1st Sem" } as unknown as ReportContext);
    expect(excel.tables).toHaveLength(1);
    expect(excel.tables[0].heading).toBe("ISSUES AND CONCERNS, SOLUTIONS AND RECOMMENDATIONS");
    expect(JSON.stringify(excel)).not.toContain("SUMMARY OF STUDENT INTERNS");
  });

  it("still rejects content that isn't an Annex C", () => {
    expect(parseAnnualContent(null)).toBeNull();
    expect(parseAnnualContent({ summary: [] })).toBeNull();
  });
});
