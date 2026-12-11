/// <reference types="node" />
// Batch 37 (d): ang Signed MOA sa listahan ay bumubukas lang sa MOA files dialog (hindi sa buong Edit company).
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");

describe("Signed MOA files open on their own", () => {
  const page = read("pages/coordinator/HostTraining.tsx");
  const listing = read("components/companies/CompanyListing.tsx");
  const dialog = read("components/companies/MoaFilesDialog.tsx");

  it("the list's Signed MOA cell, row menu and phone card all call onManageMoa", () => {
    // Cell (Upload / N files), ginagamit din ng phone card (phoneValue → cell)
    expect(listing).toMatch(/case "moaFiles": \{[\s\S]*?onClick=\{\(\) => onManageMoa\(c, d\)\}/);
    expect(listing).toMatch(/onClick=\{\(\) => onManageMoa\(c, d\)\}>\s*<Paperclip className="h-4 w-4" \/> Signed MOA files/);
    expect(listing).toContain('case "moaFiles": case "deployed": return cell(r, key);');
    expect(listing).not.toMatch(/onManageMoa\(c, d\)[^\n]*onEditDepartment|onEditDepartment\(c, d\)[^\n]*Paperclip/);
  });

  it("onManageMoa opens the MOA files dialog, not Edit company; Edit department still opens Edit company", () => {
    expect(page).toContain("onManageMoa={(c, d) => setMoaTarget({ companyId: c.id, departmentId: d.id })}");
    expect(page).not.toMatch(/onManageMoa=\{[^}]*setCompanyForm/);
    expect(page).toContain("onEditDepartment={(c, d) => setCompanyForm({ company: c, focusDepartmentId: d.id })}");
    expect(page).toContain("<MoaFilesDialog");
    expect(page).toContain("readOnly={readOnly || moaCompany.archived || moaDepartment.archived}");
    // Ang department ay kinukuha ulit sa sariwang listahan, kaya nakikita agad ang bagong upload
    expect(page).toContain("moaCompany.departments.find((d) => d.id === moaTarget?.departmentId)");
  });

  it("a company-only (N/A) department is shown as the company", () => {
    expect(dialog).toContain("const companyOnly = isPlaceholderDepartment(department.name);");
    expect(dialog).toContain("`${companyName} (no departments)`");
    expect(dialog).toContain("uploaded to ${where}.");
  });

  it("fits a 360 px phone (the sections can shrink, so long names are cut instead of the buttons)", () => {
    expect(dialog).toContain('<section className="flex min-w-0 flex-col gap-2">');
    expect(dialog).toContain('<section className="flex min-w-0 flex-col gap-3 border-t pt-4">');
  });

  it("the Edit company modal keeps its own file section", () => {
    expect(read("components/companies/CompanyFormDialog.tsx")).toContain("<MoaFilesPanel");
  });
});
