/// <reference types="node" />
// Batch 36: Remove ng company (walang Undo). Gawa-gawang datos lang.
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import { mustType, removeText, typedOk } from "@/lib/companyRemove";
import type { CompanyMatch } from "@/types/companyListing";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");
const many = (n: number): CompanyMatch[] => Array.from({ length: n }, (_, i) =>
  ({ id: i + 1, name: `Tala ${i + 1}`, natureId: null, natureOther: null, archived: false }));

describe("remove companies", () => {
  it("says how many, that there is no undo, and what is skipped", () => {
    const t = removeText(many(78));
    expect(t.title).toBe("Remove 78 companies?");
    expect(t.description).toContain("This can't be undone. Tala 1, Tala 2, Tala 3 and 75 more.");
    expect(t.skipped).toContain("signed MOA files are skipped");
    expect(t.confirm).toBe("Remove 78 companies");
    expect(removeText(many(1)).title).toBe("Remove Tala 1?");
    expect(removeText(many(620)).title).toBe("Remove 500 companies?");
    expect(removeText(many(620)).description).toContain("Only the first 500 of 620");
  });

  it("needs the count typed above 10", () => {
    expect([10, 11].map(mustType)).toEqual([false, true]);
    expect(typedOk(10, "")).toBe(true);
    expect(typedOk(78, "")).toBe(false);
    expect(typedOk(78, "7")).toBe(false);
    expect(typedOk(78, " 78 ")).toBe(true);
  });

  it("has one path for the bar and the row menu, a red button, and always shows the result with its CSV", () => {
    const listing = read("components/companies/CompanyListing.tsx");
    expect(listing.match(/<RemoveCompanies/g)?.length).toBe(1);
    expect(listing).toContain("onRemove={() => setRemoving(selectedCompanies)}");
    expect(listing).toContain("{online && !readOnly && (");
    const remove = read("components/companies/bulk/RemoveCompanies.tsx");
    expect(remove).toContain("destructive confirmDisabled={!typedOk(text.count, typed)}");
    expect(remove).toContain('resultCsv(result, "removed")');
    expect(listing, "no leftover nature Undo after a removal").toContain("key={`${semesterId}:${removals}`}");
    expect(remove).not.toMatch(/Undo2|onUndo/);
  });
});
