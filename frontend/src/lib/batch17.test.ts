import { describe, expect, it } from "vitest";
import {
  CHOOSE_DEPARTMENT, deployFields, departmentText, editCompanyHref, isPlaceholderDepartment, NO_DEPARTMENT_YET,
  NO_FREE_SLOTS, noDepartmentYetHref, placementLine, slotsValue,
} from "@/lib/companyDepartments";

/**
 * Batch 17: hindi kailangan ang department kapag walang department ang company. Kapareho ng mga mensahe at
 * tuntunin ng CompanyDepartments sa server.
 */
const java = import.meta.glob<string>(
  ["../../../backend/src/main/java/com/iodev/practicum/service/CompanyDepartments.java"],
  { query: "?raw", import: "default", eager: true },
);
const server = Object.values(java)[0] ?? "";

describe("Batch 17: same messages as the server", () => {
  it("uses the server's exact text", () => {
    expect(server).toContain(`"${CHOOSE_DEPARTMENT}"`);
    expect(server).toContain(`"${NO_FREE_SLOTS}"`);
    expect(server).toContain(`"${NO_DEPARTMENT_YET}"`);
  });
});

describe("Batch 17: deployFields", () => {
  it("asks for a department when the company has departments", () => {
    expect(deployFields(true, null)).toEqual({ showDepartment: true, askSlots: false, full: false, note: null });
    // Hindi pa alam (naglo-load): ang dating anyo
    expect(deployFields(undefined, null).showDepartment).toBe(true);
  });

  it("asks for slots when the company has no departments and no slots yet", () => {
    const f = deployFields(false, { exists: false, archived: false, slots: 0, filled: 0 });
    expect(f.showDepartment).toBe(false);
    expect(f.askSlots).toBe(true);
    expect(f.full).toBe(false);
    expect(deployFields(false, null).askSlots).toBe(true);
  });

  it("uses the company's slots when they exist", () => {
    const f = deployFields(false, { exists: true, archived: false, slots: 5, filled: 2 });
    expect(f).toMatchObject({ showDepartment: false, askSlots: false, full: false });
    expect(f.note).toContain("2 of 5 used");
  });

  it("says there are no free slots when full or archived (never an empty list)", () => {
    expect(deployFields(false, { exists: true, archived: false, slots: 3, filled: 3 }))
      .toMatchObject({ full: true, note: NO_FREE_SLOTS });
    expect(deployFields(false, { exists: true, archived: true, slots: 9, filled: 0 }))
      .toMatchObject({ full: true, note: NO_FREE_SLOTS });
  });
});

describe("Batch 17: screen text", () => {
  it("treats blank and N/A as company only", () => {
    expect(isPlaceholderDepartment(null)).toBe(true);
    expect(isPlaceholderDepartment(" n/a ")).toBe(true);
    expect(isPlaceholderDepartment("IT")).toBe(false);
    expect(departmentText("N/A")).toBe("—");
    expect(departmentText(null)).toBe("—");
    expect(departmentText(" IT ")).toBe("IT");
  });

  it("shows the company alone for company-only placements", () => {
    expect(placementLine("Acme", "N/A")).toBe("Acme");
    expect(placementLine("Acme", "")).toBe("Acme");
    expect(placementLine("Acme", "IT")).toBe("Acme – IT");
  });

  it("links to Edit company and to the No department yet filter", () => {
    expect(editCompanyHref(7)).toBe("/coordinator/host-training-establishments?edit=7");
    expect(noDepartmentYetHref(7)).toBe("/coordinator/students?tab=company-info&ci_company=7&ci_dept=0");
  });

  it("accepts slots from 1 to 500 only", () => {
    expect(slotsValue("5")).toBe(5);
    expect(slotsValue(" 500 ")).toBe(500);
    expect(slotsValue("0")).toBeNull();
    expect(slotsValue("501")).toBeNull();
    expect(slotsValue("2.5")).toBeNull();
    expect(slotsValue("")).toBeNull();
  });
});
