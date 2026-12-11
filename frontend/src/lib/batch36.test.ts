/// <reference types="node" />
// Batch 36: bulk sa Company & department list. Gawa-gawang datos lang.
import { readFileSync, readdirSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import {
  clearNature, COMPANY_BULK_MAX, companies, firstNames, overLimit, resultCsv, resultFileName, setNature, suggestChanges,
  undoOf, wholeCompany, willRun,
} from "@/lib/companyBulk";
import type { CompanyMatch } from "@/types/companyListing";
import type { BulkItemsResult } from "@/types/students";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");
const NATURES = [{ id: 1, name: "Industry" }, { id: 2, name: "Government" }, { id: 3, name: "Business" }, { id: 4, name: "Other" }];

const co = (id: number, name: string, extra: Partial<CompanyMatch> = {}): CompanyMatch =>
  ({ id, name, natureId: null, natureOther: null, archived: false, ...extra });

function result(items: [number, string | null, boolean, string?][]): BulkItemsResult {
  const results = items.map(([id, name, ok, reason]) => ({ id, name, ok, status: null, reason: reason ?? null, emailSent: null }));
  const done = results.filter((r) => r.ok).length;
  return { done, skipped: results.length - done, problems: [], results, emailsNotSent: 0 };
}

describe("nature changes", () => {
  it("send ids with the nature the user saw, never the filter", () => {
    const list = [co(1, "Tala Trading"), co(2, "Hiraya Inn", { natureId: 4, natureOther: "Hospitality" })];
    expect(setNature(list, 3, "")).toEqual([
      { id: 1, natureId: 3, natureOther: null, seenNatureId: null, seenNatureOther: null },
      { id: 2, natureId: 3, natureOther: null, seenNatureId: 4, seenNatureOther: "Hospitality" },
    ]);
    expect(setNature(list, 4, "  Food   stall ")[0].natureOther).toBe("Food stall");
    expect(clearNature(list)[1]).toEqual({ id: 2, natureId: null, natureOther: null, seenNatureId: 4, seenNatureOther: "Hospitality" });
  });

  it("suggest only for companies without a nature, with a count per nature", () => {
    const s = suggestChanges([
      co(1, "Tala Trading"), co(2, "Malaya Bakeshop"), co(3, "Municipality of San Isidro"), co(4, "Hiraya"),
      co(5, "Bituin Enterprises", { natureId: 1 }), co(6, "Lakan Store", { archived: true }),
    ], NATURES);
    expect(s.items.map((i) => [i.id, i.natureId])).toEqual([[1, 3], [2, 3], [3, 2]]);
    expect(s.byNature).toEqual([{ name: "Government", count: 1 }, { name: "Business", count: 2 }]);
    expect([s.blank, s.kept]).toEqual([1, 2]);
  });
});

describe("undo", () => {
  const list = [co(1, "Tala"), co(2, "Hiraya", { natureId: 4, natureOther: "Hospitality" }), co(3, "Lakan", { natureId: 1 })];
  it("reverses only what was done, and checks that nobody changed it since", () => {
    const sent = setNature(list, 3, "");
    const u = undoOf("Set nature", sent, result([[1, "Tala", true], [2, "Hiraya", true], [3, "Lakan", false, "x"]]), NATURES);
    expect(u?.items).toEqual([
      { id: 1, natureId: null, natureOther: null, seenNatureId: 3, seenNatureOther: null },
      { id: 2, natureId: 4, natureOther: "Hospitality", seenNatureId: 3, seenNatureOther: null },
    ]);
    expect(u?.lost).toBe(0);
  });
  it("leaves out an old Other without a description (the rules no longer allow it)", () => {
    const old = [co(1, "Tala"), co(2, "Luma", { natureId: 4 })];
    const u = undoOf("Clear nature", clearNature(old), result([[1, "Tala", true], [2, "Luma", true]]), NATURES);
    expect(u?.items.map((i) => i.id)).toEqual([1]);
    expect(u?.lost).toBe(1);
  });
  it("is not offered when nothing was done", () => {
    expect(undoOf("Set nature", setNature(list, 3, ""), result([[1, "Tala", false, "x"]]), NATURES)).toBeNull();
  });
});

describe("texts and limit", () => {
  it("count companies, not rows", () => {
    expect(companies(1)).toBe("1 company");
    expect(companies(78)).toBe("78 companies");
    expect(firstNames([co(1, "A"), co(2, "B")])).toBe("A, B");
    expect(firstNames([co(1, "A"), co(2, "B"), co(3, "C"), co(4, "D"), co(5, "E")])).toBe("A, B, C and 2 more");
  });
  it("say so before running when more than 500 are selected", () => {
    const java = readFileSync(fileURLToPath(new URL(
      "../../../backend/src/main/java/com/iodev/practicum/service/CompanyBulkRunner.java", import.meta.url)), "utf8");
    expect(java).toContain(`MAX = ${COMPANY_BULK_MAX};`);
    expect(overLimit(500)).toBe("");
    expect(overLimit(620)).toContain("Only the first 500 of 620");
    expect(willRun(620)).toBe(500);
  });
  it("warn that the whole company is affected when a filter is on", () => {
    expect(wholeCompany(false)).toBe("");
    expect(wholeCompany(true)).toContain("departments hidden by your filter");
  });
});

describe("results CSV", () => {
  it("lists every name with its reason and is safe to open in Excel", () => {
    const csv = resultCsv(result([[1, "=HYPERLINK(1)", true], [2, "Tala, Inc.", false, "2 students are placed here. Move them first."], [3, null, false, "Not your company."]]), "archived");
    const lines = csv.replace("﻿", "").trim().split("\r\n");
    expect(lines).toEqual([
      "Company,Result,Reason",
      "'=HYPERLINK(1),archived,",
      '"Tala, Inc.",Not done,2 students are placed here. Move them first.',
      "#3,Not done,Not your company.",
    ]);
    expect(resultFileName("archive", new Date(2026, 11, 10, 9, 5))).toBe("company-archive-results-2026-12-10-0905.csv");
  });
});

describe("the list", () => {
  const listing = read("components/companies/CompanyListing.tsx");
  const bar = read("components/companies/bulk/CompanyBulkBar.tsx");
  it("selects companies from every matching page and resets per semester", () => {
    expect(listing).toContain("useRowSelection(matches.map((m) => m.id), pageCompanies, String(semesterId))");
    expect(listing).toContain("new Set(rows.map((r) => r.companyId))");
    expect(listing).toMatch(/<CompanyBulkBar key=\{`?\$?\{?semesterId/);
    expect(listing.match(/Select all \{matches\.length\} matching/g)?.length, "desktop and phone").toBe(2);
    expect(listing).toContain("colSpan={visible.length + 3}");
  });
  it("turns the changes off in an archived semester and offline; export stays in an archived semester", () => {
    expect(bar).toContain("const locked = readOnly || !online || busy;");
    const buttons = bar.slice(bar.indexOf("const buttons = ("), bar.indexOf("const ids ="));
    for (const b of buttons.match(/<Button[^]*?<\/Button>/g) ?? []) {
      if (b.includes("Export")) expect(b).toContain("disabled={!online || busy}");
      else expect(b, b).toMatch(/disabled=\{locked/);
    }
  });
  it("offers Undo only for the last action", () => {
    const run = bar.slice(bar.indexOf("async function run("), bar.indexOf("async function changeNature("));
    expect(run).toContain("setUndo(null);");
  });
  it("shares the bar and the nature dialog with the company import", () => {
    const imp = read("components/companies/import/BulkActions.tsx");
    for (const text of [imp, bar]) {
      expect(text).toContain("<BulkBarShell");
      expect(text).toContain("<NatureDialog");
    }
    expect(read("components/companies/bulk/BulkBarShell.tsx")).toContain('side="bottom"');
  });
  const files = [...readdirSync(join(SRC, "components/companies/bulk")).map((f) => `components/companies/bulk/${f}`),
    "components/students/BulkResultDialog.tsx"];
  it.each(files)("%s: every SheetTitle/DialogTitle has pr-8", (f) => {
    for (const t of read(f).match(/<(SheetTitle|DialogTitle)\b[^>]*>/g) ?? []) expect(t, f).toContain("pr-8");
  });
});
