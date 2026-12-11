/// <reference types="node" />
// Batch 37 (c): MOA dates sa company import. Parehong mga kaso ng server (company-import-moa-cases.json). Gawa-gawa lang.
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import { FIELDS, FIELD_LABELS, check, fieldOf, forServer, moaDate, type ReviewRow } from "@/lib/companyImport";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");
const cases = JSON.parse(readFileSync(fileURLToPath(new URL(
  "../../../backend/src/test/resources/company-import-moa-cases.json", import.meta.url)), "utf8")) as {
  dates: [string, string | null, string | null, string | null][];
};

const row = (over: Partial<ReviewRow>): ReviewRow => ({
  line: 2, name: "Tala Trading", address: "Poblacion", supervisorName: "Pedro Penduko", supervisorPosition: "Manager",
  contactNumber: "", natureId: null, natureText: "", natureOther: "", slots: "", supervisorContact: "", supervisorEmail: "",
  keepName: false, keepSupervisor: false, allowSimilar: false, id: "r2", natureSuggested: false, excluded: false, ...over,
});

describe("MOA dates in the company import", () => {
  it("reads the same dates as the server", () => {
    expect(cases.dates.length).toBeGreaterThanOrEqual(15);
    for (const [raw, iso, code, problem] of cases.dates) {
      const d = moaDate(raw, "MOA start date");
      expect([raw, d.iso, d.code, d.problem]).toEqual([raw, iso, code, problem]);
    }
    expect(moaDate("03/04/2026", "x").choices).toEqual(["2026-03-04", "2026-04-03"]);
  });

  it("finds the columns by their usual names", () => {
    expect(FIELDS).toContain("moaStart");
    expect(FIELD_LABELS.moaExpiration).toBe("MOA expiration");
    expect(fieldOf("Start of MOA")).toBe("moaStart");
    for (const h of ["MOA end", "End of MOA", "Validity", "MOA expiration"]) expect(fieldOf(h)).toBe("moaExpiration");
  });

  it("a bad date needs attention; a good one is sent", () => {
    const [bad, order, fine] = check([
      forServer(row({ moaStart: "03/04/2026" })),
      forServer(row({ line: 3, name: "Bituin Motors", moaStart: "2026-06-01", moaExpiration: "2026-05-01" })),
      forServer(row({ line: 4, name: "Malaya Bakeshop", moaStart: "March 4, 2026" })),
    ], [], []);
    expect(bad.status).toBe("ATTENTION");
    expect(bad.messages[0].code).toBe("MOA_START_AMBIGUOUS");
    expect(order.messages[0].code).toBe("MOA_ORDER");
    expect(fine.status).toBe("READY");
    expect(forServer(row({ moaStart: " 2026-03-04 " })).moaStart).toBe("2026-03-04");
  });

  it("the row sheet has the two fields and the Use buttons", () => {
    const sheet = read("components/companies/import/RowSheet.tsx");
    expect(sheet).toContain('(["moaStart", "moaExpiration"] as const)');
    expect(sheet).toContain("Use {iso}");
    expect(read("pages/coordinator/CompanyImport.tsx")).toContain("moaStart: s(r.moaStart), moaExpiration: s(r.moaExpiration),");
  });
});
