/// <reference types="node" />
// Batch 37 (a): bawat company ay may N/A na department; "No slots yet". Gawa-gawang datos lang.
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import { deployFields, NO_SLOTS_YET, slotsMeterText } from "@/lib/companyDepartments";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");

describe("No slots yet", () => {
  it("the meter says No slots yet for 0 slots and nobody placed", () => {
    expect(slotsMeterText(0, 0)).toBe(NO_SLOTS_YET);
    expect(slotsMeterText(0, 3)).toBe("0/3 placed");
    expect(slotsMeterText(2, 2)).toBe("2/2 placed");
    // May student pero 0 ang slots (lumang datos): ipinapakita pa rin ang bilang
    expect(slotsMeterText(1, 0)).toBe("1/0 placed");
  });

  it("the Slots filter has No slots yet as a third option", () => {
    const listing = read("components/companies/CompanyListing.tsx");
    expect(listing).toMatch(/<NativeSelectOption value="none">\{NO_SLOTS_YET\}<\/NativeSelectOption>/);
    expect(read("components/companies/listing/useCompanyListing.ts")).toContain('["all", "open", "full", "none"]');
    expect(read("types/companyListing.ts")).toContain('"all" | "open" | "full" | "none"');
  });

  it("deploying to a company whose N/A has no slots yet asks for slots (the server reports it as not there yet)", () => {
    const f = deployFields(false, { exists: false, archived: false, slots: 0, filled: 0 });
    expect(f.askSlots).toBe(true);
    expect(f.full).toBe(false);
  });
});

describe("Add company: slots are optional when the company has no departments", () => {
  it("blank slots are sent as null and the hint says so", () => {
    const form = read("components/companies/CompanyFormDialog.tsx");
    expect(form).toContain("Leave it blank if you don't know yet.");
    expect(form).toContain("or blank for no slots yet.");
    // Batch 37 (b): ang payload ay nasa lib/companyEdit (departmentsPayload)
    expect(read("lib/companyEdit.ts")).toContain("naSlots: na.slots.trim() ? Number(na.slots) : null,");
  });
});
