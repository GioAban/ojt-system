/// <reference types="node" />
// Batch 37 (e): ang Nature of business sa listahan ay binabago sa maliit na editor, hindi sa buong Edit company.
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import {
  NATURE_NOT_FOUND, NATURE_SAVE_FAILED, natureChangeOf, natureDraftError, natureDraftOf, natureLabelOf, natureSaveProblem,
} from "@/lib/companyNatureEdit";
import type { BulkItemsResult } from "@/types/students";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");

const natures = [{ id: 1, name: "Business" }, { id: 2, name: "Government" }, { id: 9, name: "Other" }];
const plain = { id: 7, natureId: 1, natureOther: null };
const withOther = { id: 8, natureId: 9, natureOther: "  Food   service " };
const none = { id: 5, natureId: null, natureOther: null };

function result(over: Partial<BulkItemsResult>): BulkItemsResult {
  return { done: 0, skipped: 0, problems: [], results: [], emailsNotSent: 0, ...over };
}

describe("Nature of business rules (the same as Edit company and the bulk Set nature)", () => {
  it("starts from the company's nature; the description only for Other", () => {
    expect(natureDraftOf(plain, natures)).toEqual({ natureId: "1", other: "" });
    expect(natureDraftOf(withOther, natures)).toEqual({ natureId: "9", other: "Food service" });
    expect(natureDraftOf(none, natures)).toEqual({ natureId: "", other: "" });
    // Lumang paliwanag sa hindi "Other": hindi ipinapakita (pareho sa CompanyNatures.storedOther)
    expect(natureDraftOf({ id: 3, natureId: 2, natureOther: "x" }, natures).other).toBe("");
  });

  it("Other needs a description of at most 100 characters; clearing is allowed", () => {
    expect(natureDraftError({ natureId: "9", other: "   " }, natures)).toBe("Please specify the nature of business.");
    expect(natureDraftError({ natureId: "9", other: "x".repeat(101) }, natures)).toBe("Keep it under 100 characters.");
    expect(natureDraftError({ natureId: "9", other: "x".repeat(100) }, natures)).toBeNull();
    expect(natureDraftError({ natureId: "", other: "" }, natures)).toBeNull();
    expect(natureDraftError({ natureId: "2", other: "" }, natures)).toBeNull();
  });

  it("an unknown nature is refused with the server's words", () => {
    expect(NATURE_NOT_FOUND).toBe("Selected nature was not found.");
    expect(natureDraftError({ natureId: "404", other: "" }, natures)).toBe(NATURE_NOT_FOUND);
    expect(read("../../backend/src/main/java/com/iodev/practicum/service/CompanyNatures.java"))
      .toContain('NOT_FOUND = "Selected nature was not found."');
  });

  it("sends one bulk change with what the user saw, or nothing when unchanged", () => {
    expect(natureChangeOf(plain, { natureId: "1", other: "ignored" }, natures)).toBeNull();
    expect(natureChangeOf(withOther, { natureId: "9", other: "Food service" }, natures)).toBeNull();
    expect(natureChangeOf(plain, { natureId: "2", other: "stale text" }, natures))
      .toEqual({ id: 7, natureId: 2, natureOther: null, seenNatureId: 1, seenNatureOther: null });
    expect(natureChangeOf(plain, { natureId: "", other: "" }, natures))
      .toEqual({ id: 7, natureId: null, natureOther: null, seenNatureId: 1, seenNatureOther: null });
    expect(natureChangeOf(withOther, { natureId: "9", other: " Catering  " }, natures))
      .toEqual({ id: 8, natureId: 9, natureOther: "Catering", seenNatureId: 9, seenNatureOther: "Food service" });
  });

  it("shows the result at once (the description for Other, Not specified when cleared)", () => {
    expect(natureLabelOf(natures, 2, null)).toBe("Government");
    expect(natureLabelOf(natures, 9, "Catering")).toBe("Catering");
    expect(natureLabelOf(natures, null, null)).toBeNull();
  });

  it("a refusal from the server is shown in the editor", () => {
    expect(natureSaveProblem(result({ done: 1 }))).toBeNull();
    expect(natureSaveProblem(result({ skipped: 1, results: [{ id: 7, name: "A", ok: false, status: null,
      reason: "Archived. Restore it first.", emailSent: null }] }))).toBe("Archived. Restore it first.");
    expect(natureSaveProblem(result({ skipped: 1 }))).toBe(NATURE_SAVE_FAILED);
  });
});

describe("Nature of business cell", () => {
  const listing = read("components/companies/CompanyListing.tsx");
  const cell = read("components/companies/listing/NatureCell.tsx");

  it("the list row and the phone card open the small editor, not Edit company", () => {
    expect(listing).toContain('return natureCell(r, "cell") ?? <span className="block px-2 py-1">{text(natureLabel(r.nature))}</span>;');
    expect(listing).toContain('case "nature": return natureCell(r, "phone") ?? text(natureLabel(r.nature));');
    expect(listing).toContain('if (key === "nature") return null;');
    expect(listing).not.toContain("Change it in Edit company");
  });

  it("is read-only offline, in an archived semester and for an archived company", () => {
    expect(listing).toContain("if (!online || readOnly || r.companyArchived || !c) return null;");
  });

  it("uses the Batch 36 bulk path with one company, and updates the row at once", () => {
    expect(cell).toContain("await bulkNature(semesterId, [change]);");
    expect(listing).toContain("list.patchRows((x) => x.companyId === r.companyId, { natureId, nature });");
  });

  it("Not specified, Other with a description, Save and Cancel, Enter saves, the error inside", () => {
    expect(cell).toContain('<NativeSelectOption value="">{NATURE_NOT_SPECIFIED}</NativeSelectOption>');
    expect(cell).toContain("maxLength={NATURE_OTHER_MAX}");
    expect(cell).toContain('<p role="alert" className="text-sm text-destructive">{error}</p>');
    expect(cell).toContain('onSubmit={(e) => void save(e)} onKeyDown={onKeyDown}');
    expect(cell).toMatch(/>Cancel<\/Button>/);
    expect(cell).toContain("<PopoverContent");
    expect(cell).toContain("<Dialog open={open} onOpenChange={openChange}>");
  });

  it("Edit company from the row menu and the Batch 36 Undo stay", () => {
    expect(listing).toMatch(/onClick=\{\(\) => onEditCompany\(c\)\}>\s*<Pencil className="h-4 w-4" \/> Edit company/);
    expect(read("pages/coordinator/HostTraining.tsx")).toContain("onEditCompany={(c) => setCompanyForm({ company: c })}");
    expect(read("components/companies/bulk/CompanyBulkBar.tsx")).toContain("if (data && data.done > 0) setUndo(undoOf(title, items, data, natures));");
  });
});
