/// <reference types="node" />
// Batch 37 (b): ang buong Edit company. Gawa-gawang datos lang.
import { readFileSync, existsSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import {
  FILES_AT_ONCE, MOA_END_BEFORE_START, blankDepartment, departmentFrom, departmentsPayload, editableDepartments,
  hasActiveDepartments, moaErrors, moveQuestion, naFrom, naHasMoa,
} from "@/lib/companyEdit";
import type { DepartmentItem } from "@/types/company";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");

const dep = (over: Partial<DepartmentItem>): DepartmentItem => ({
  id: 1, name: "Kitchen", slots: 3, filled: 0, supervisorFullname: null, supervisorPosition: null,
  supervisorContactNumber: null, supervisorEmail: null, status: "APPROVED", moaStart: null, moaExpiration: null,
  archived: false, moaFiles: [], deployed: 0, ...over,
});
const file = { id: 9, name: "signed.pdf", contentType: "application/pdf", size: 10, uploadedAt: null };

describe("Edit company: departments", () => {
  it("shows real departments (archived last), not N/A or declined ones", () => {
    const list = editableDepartments([
      dep({ id: 1, name: "Office", archived: true }),
      dep({ id: 2, name: "N/A" }),
      dep({ id: 3, name: "Kitchen", status: "PENDING" }),
      dep({ id: 4, name: "Store", status: "DECLINED" }),
    ]);
    expect(list.map((d) => d.id)).toEqual([3, 1]);
    expect(hasActiveDepartments([dep({ name: "Office", archived: true })])).toBe(false);
    const row = departmentFrom(dep({ status: "PENDING", moaExpiration: "2027-01-31T00:00:00", archived: true }));
    expect(row.approved).toBe(false);
    expect(row.moaExpiration).toBe("2027-01-31");
    expect(row.wasArchived).toBe(true);
  });

  it("the company-only part keeps blank slots as No slots yet", () => {
    const na = naFrom([dep({ id: 7, name: "N/A", slots: 0, moaFiles: [file] })]);
    expect(na.id).toBe(7);
    expect(na.slots).toBe("");
    expect(naHasMoa(na)).toBe(true);
    expect(moveQuestion(na, "Kitchen")).toBe("Move 1 signed MOA file to Kitchen?");
    expect(moveQuestion({ ...na, moaStart: "2026-01-01", files: [] }, "")).toBe("Move the MOA dates to the first department?");
  });

  it("checks MOA dates like the server", () => {
    expect(moaErrors("", "")).toEqual({});
    expect(moaErrors("2026-13-40", "").start).toBe("MOA start date must look like 2026-10-30.");
    expect(moaErrors("", "1999-01-01").end).toBe("MOA expiration date must be between the years 2000 and 2100.");
    expect(moaErrors("2026-06-01", "2026-05-01").end).toBe(MOA_END_BEFORE_START);
    expect(moaErrors("2026-06-01", "2027-05-31")).toEqual({});
  });

  it("sends every field; blank dates clear them", () => {
    const row = { ...blankDepartment(), id: 5, name: " Kitchen ", slots: "4", approved: false, moaStart: "", moaExpiration: "2027-01-31" };
    const yes = departmentsPayload(true, [row], naFrom([]), true);
    expect(yes.moveNaMoa).toBe(true);
    expect(yes.departments[0]).toMatchObject({
      id: 5, name: "Kitchen", slots: 4, status: "PENDING", archived: false, moaStart: "", moaExpiration: "2027-01-31",
    });
    const no = departmentsPayload(false, [], { ...naFrom([]), slots: "", moaStart: "2026-01-01", approved: true }, true);
    expect(no).toMatchObject({ hasDepartments: false, naSlots: null, naMoaStart: "2026-01-01", naStatus: "APPROVED", moveNaMoa: false });
  });
});

describe("Edit company: screen", () => {
  const dialog = read("components/companies/CompanyFormDialog.tsx");
  const panel = read("components/companies/edit/MoaFilesPanel.tsx");

  it("has every editable field of the company and its departments", () => {
    for (const label of [
      "Company name", "Nature of business", "Contact number", "Skills needed", "Description",
      "ID presented by the supervisor", "ID number", "Company status", "Approval", "Department name", "Slots",
      "MOA start", "MOA expiration", "MOA state", "Add department", "Status",
    ]) expect(dialog).toContain(`${label}`);
    expect(dialog).toContain("<MoaFilesPanel");
    expect(dialog).toContain("COMPANY_APPROVED"); // tingin lang (Q10)
  });

  it("is a bottom sheet on a phone with the close button clear of the title", () => {
    expect(dialog).toContain("useIsMobile()");
    expect(dialog).toMatch(/SheetContent side="bottom"/);
    expect(dialog).toMatch(/<SheetTitle className="pr-8">/);
    expect(dialog).toMatch(/SheetFooter className="sticky bottom-0/);
    expect(dialog).toContain('size="3xl"');
  });

  it("says files change right away and asks before deleting one", () => {
    expect(FILES_AT_ONCE).toBe("Files are uploaded and deleted right away, not when you press Save.");
    expect(panel).toContain("{FILES_AT_ONCE}");
    expect(panel).toContain("<ConfirmDialog");
    expect(panel).toContain("destructive");
    expect(panel).toContain("Save the department first to attach files.");
    expect(panel).toMatch(/type="file" multiple/);
  });

  it("is read-only in an archived semester and offline", () => {
    expect(dialog).toContain("const locked = readOnly || archivedCompany || !online;");
    expect(dialog).toContain("<fieldset disabled={locked}");
  });

  it("Edit department and MOA files open it at that department; the old dialogs stay", () => {
    const page = read("pages/coordinator/HostTraining.tsx");
    expect(page).toContain("onEditDepartment={(c, d) => setCompanyForm({ company: c, focusDepartmentId: d.id })}");
    expect(page).toContain("onManageMoa={(c, d) => setCompanyForm({ company: c, focusDepartmentId: d.id })}");
    expect(page).toContain("readOnly={readOnly}");
    expect(existsSync(join(SRC, "components/companies/DepartmentFormDialog.tsx"))).toBe(true);
    expect(existsSync(join(SRC, "components/companies/MoaFilesDialog.tsx"))).toBe(true);
  });
});
