/// <reference types="node" />
// Batch 35: company import (Host Training Estab.) at opsyonal na nature. Gawa-gawang datos lang.
import { readFileSync, readdirSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import {
  applyBulk, canIncludeDuplicate, check, clean, exactKey, fieldOf, forServer, key, notAPerson, people, resultRows,
  statuses, twoCompanies, undo, UNDO_MAX, value, type ReviewRow, type RuleRow,
} from "@/lib/companyImport";
import { suggestGroup, suggestNatureId } from "@/lib/companyImportNature";
import { fixCase, isOneCase } from "@/lib/companyImportCase";
import { NATURE_NOT_SPECIFIED, natureLabel } from "@/lib/company";
import { toCsv } from "@/lib/safeCsv";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");
const CASES = JSON.parse(readFileSync(fileURLToPath(new URL(
  "../../../backend/src/test/resources/company-import-cases.json", import.meta.url)), "utf8"));

const NATURES = [{ id: 1, name: "Industry" }, { id: 2, name: "Government" }, { id: 3, name: "Business" }, { id: 4, name: "Other" }];

function review(r: RuleRow, extra: Partial<ReviewRow> = {}): ReviewRow {
  return { ...r, id: `r${r.line}`, natureSuggested: false, excluded: false, ...extra };
}

describe("shared cases with the Java rules (company-import-cases.json)", () => {
  it("cleans cells the same way", () => {
    for (const [input, out] of CASES.clean) expect(clean(input), input).toBe(out);
  });
  it("treats N/A, none and TBA as blank", () => {
    for (const [input, out] of CASES.value) expect(value(input), input).toBe(out);
  });
  it("uses the same duplicate key (accents and Inc/Corp folded)", () => {
    for (const [a, b, same] of CASES.key) expect(key(a) === key(b), `${a} vs ${b}`).toBe(same);
    expect(exactKey("Sta. Niña  Hall")).toBe(exactKey("STA. NINA HALL"));
  });
  it("sees an office that is not a person", () => {
    for (const [name, out] of CASES.notAPerson) expect(notAPerson(name), name).toBe(out);
  });
  it("recognises the sample's and the template's headers", () => {
    for (const [h, f] of CASES.headers) expect(fieldOf(h), h).toBe(f);
  });
  it("gives every shared row the same status and messages as the server", () => {
    const out = check(CASES.check.rows, CASES.check.existing, CASES.check.natures);
    expect(out.map((c) => ({ line: c.line, status: c.status, codes: c.messages.map((m) => m.code) })))
      .toEqual(CASES.check.expected);
  });
});

describe("review rows", () => {
  const rows: ReviewRow[] = CASES.check.rows.map((r: RuleRow) => review(r));

  it("excluding the first of two duplicates makes the other one Ready", () => {
    const s = statuses(rows.map((r) => (r.line === 2 ? { ...r, excluded: true } : r)), CASES.check.existing, NATURES);
    expect(s.get("r2")?.status).toBe("EXCLUDED");
    expect(s.get("r6")?.status).toBe("READY");
  });

  it("an unconfirmed suggestion is never sent", () => {
    const r = review(CASES.check.rows[0], { natureId: 2, natureSuggested: true });
    expect(forServer(r).natureId).toBeNull();
    expect(forServer({ ...r, natureSuggested: false }).natureId).toBe(2);
  });

  it("a similar name can be included, the exact same name can't", () => {
    const s = statuses(rows, CASES.check.existing, NATURES);
    expect(canIncludeDuplicate(s.get("r6"))).toBe(true);
    expect(canIncludeDuplicate(s.get("r12"))).toBe(false);
  });

  it("two people and two companies are seen", () => {
    expect(people("Ana Bituin / Ben Tala")).toEqual(["Ana Bituin", "Ben Tala"]);
    expect(twoCompanies("Bayani Builders / Lakan Steel")).toBe(true);
    expect(twoCompanies("A/B Printing")).toBe(false);
  });
});

describe("bulk actions and undo", () => {
  const base = [1, 2, 3, 4].map((i) => review({ ...CASES.check.rows[0], line: i + 1, name: `Tala ${i}` }));

  it("undoes the last bulk action, also a Remove, in the original order", () => {
    let st = applyBulk(base, new Set(["r2", "r3"]), "Set nature (2)", (r) => ({ ...r, natureId: 3, natureSuggested: false }), []);
    expect(st.rows.filter((r) => r.natureId === 3)).toHaveLength(2);
    st = applyBulk(st.rows, new Set(["r3", "r4"]), "Remove (2)", () => null, st.history);
    expect(st.rows.map((r) => r.id)).toEqual(["r2", "r5"]);
    st = undo(st.rows, st.history);
    expect(st.rows.map((r) => r.id)).toEqual(["r2", "r3", "r4", "r5"]);
    expect(st.rows.find((r) => r.id === "r3")?.natureId).toBe(3);
    st = undo(st.rows, st.history);
    expect(st.rows.every((r) => r.natureId === null)).toBe(true);
    expect(st.history).toHaveLength(0);
  });

  it("keeps at most 20 steps", () => {
    let st = { rows: base, history: [] as ReturnType<typeof applyBulk>["history"] };
    for (let i = 0; i < 25; i++) st = applyBulk(st.rows, new Set(["r2"]), `Set slots ${i}`, (r) => ({ ...r, slots: String(i + 1) }), st.history);
    expect(st.history).toHaveLength(UNDO_MAX);
    expect(st.history[st.history.length - 1].label).toBe("Set slots 24");
  });
});

describe("Suggest nature: blank when in doubt, never Other", () => {
  const government = ["Municipal Hall of Sta. Niña", "LGU San Isidro", "PNP San Isidro Police Station", "Bureau of Fire Protection",
    "BFP Station 3", "COMELEC Office", "DepEd Schools Division Office", "DTI Provincial Office", "SSS Branch",
    "Sta. Niña Elementary School", "San Isidro National High School", "Sample State University", "Barangay Malaya Hall",
    "Tala Water District", "Office of the Provincial Treasurer"];
  const business = ["Liwayway Store", "Bituin Trading", "Sample Corp.", "Malaya Bakeshop", "Hiraya Inn", "Kalinaw Cafe",
    "Tala Enterprises", "Dalisay Printing Services"];
  const industry = ["Sample Rice Mill", "Tala Feed Mill", "Bayani Manufacturing Corp.", "Malaya Ice Plant"];
  const blank = ["Malaya Multi-Purpose Cooperative", "Tala Credit Coop", "Saint Bituin Academy", "Hiraya Montessori School",
    "Bayani Christian School", "Sample College of Technology", "Tala Foundation", "Bayani Builders", "Kalinaw",
    "DTI Negosyo Store", "St. Jude Elementary School"];

  it.each(government)("%s → Government", (n) => expect(suggestGroup(n)).toBe("Government"));
  it.each(business)("%s → Business", (n) => expect(suggestGroup(n)).toBe("Business"));
  it.each(industry)("%s → Industry", (n) => expect(suggestGroup(n)).toBe("Industry"));
  it.each(blank)("%s → blank", (n) => expect(suggestGroup(n)).toBeNull());

  it("maps to the nature by name and never suggests Other or a missing nature", () => {
    expect(suggestNatureId("COMELEC Office", NATURES)).toBe(2);
    expect(suggestNatureId("Liwayway Store", NATURES.filter((n) => n.name !== "Business"))).toBeNull();
    for (const n of [...government, ...business, ...industry, ...blank]) expect(suggestNatureId(n, NATURES)).not.toBe(4);
  });
});

describe("Fix capitalisation", () => {
  it.each([
    ["SSS BRANCH", "SSS Branch"],
    ["COMELEC OFFICE OF STA. NIÑA", "COMELEC Office of Sta. Niña"],
    ["DTI PROVINCIAL OFFICE", "DTI Provincial Office"],
    ["LGU OF SAN ISIDRO", "LGU of San Isidro"],
    ["DEPED SCHOOLS DIVISION", "DepEd Schools Division"],
    ["PAG-IBIG FUND", "Pag-IBIG Fund"],
    ["SAN ISIDRO AGRI-FEEDS TRADING CORP.", "San Isidro Agri-Feeds Trading Corp."],
    ["pedro penduko", "Pedro Penduko"],
    ["THE MANAGER", "The Manager"],
    ["BLDG 2, ST. JUDE (PNP)", "Bldg 2, St. Jude (PNP)"],
    ["PHASE III", "Phase III"],
    ["DepEd Pangasinan", "DepEd Pangasinan"],
  ])("%s → %s", (a, b) => expect(fixCase(a)).toBe(b));

  it("only touches cells in one case", () => {
    expect(isOneCase("ABC TRADING")).toBe(true);
    expect(isOneCase("Abc Trading")).toBe(false);
    expect(isOneCase("123")).toBe(false);
  });
});

describe("results CSV and labels", () => {
  it("is safe to open in Excel and sorted by line", () => {
    const csv = toCsv(["Line", "Company", "Result", "Reason", "Company ID"], resultRows([
      { line: 3, name: "=HYPERLINK(\"x\")", result: "FAILED", companyId: null, reason: "Enter the address." },
      { line: 2, name: "Tala Trading", result: "CREATED", companyId: 7, reason: null },
    ]));
    const lines = csv.trim().split("\r\n");
    expect(lines[1]).toBe("2,Tala Trading,CREATED,,7");
    expect(lines[2].startsWith("3,\"'=HYPERLINK")).toBe(true);
  });

  it("shows Not specified for no nature", () => {
    expect(natureLabel(null)).toBe(NATURE_NOT_SPECIFIED);
    expect(natureLabel("  ")).toBe("Not specified");
    expect(natureLabel("Business")).toBe("Business");
  });
});

describe("the close ✕ never covers a title (bulk dialog bug)", () => {
  const files = [
    "components/students/StudentBulkBar.tsx",
    ...readdirSync(join(SRC, "components/companies/import")).map((f) => `components/companies/import/${f}`),
    "pages/coordinator/CompanyImport.tsx",
  ];
  it.each(files)("%s: every SheetTitle/DialogTitle has pr-8", (f) => {
    const titles = read(f).match(/<(SheetTitle|DialogTitle)\b[^>]*>/g) ?? [];
    for (const t of titles) expect(t, f).toContain("pr-8");
  });
});
