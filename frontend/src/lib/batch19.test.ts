import { describe, expect, it } from "vitest";
import { METRICS } from "@/lib/metrics/definitions";
import { OLD_APPLICANTS_TARGET, oldApplicantsTab } from "@/lib/applicationsRemoved";

/**
 * Batch 19: inalis ang pag-apply ng student sa company. Binabasa ang mismong source (walang render) para
 * matiyak na walang natirang tawag o link sa lumang feature.
 */
const sources = import.meta.glob<string>(["../**/*.ts", "../**/*.tsx", "!../**/*.test.ts"], {
  query: "?raw",
  import: "default",
  eager: true,
});

/**
 * Mga hindi binibilang: ang lumang student request form (hindi ginagamit kahit saan, iniwan ayon sa Q2) at ang
 * helper ng redirect ng lumang link.
 */
const ALLOWED = [/\/RequestCompanyDialog\.tsx$/, /\/applicationsRemoved\.ts$/];

function filesContaining(text: string) {
  return Object.entries(sources)
    .filter(([file, src]) => src.includes(text) && !ALLOWED.some((re) => re.test(file)))
    .map(([file]) => file);
}

describe("Batch 19: student applications are gone", () => {
  it("no screen calls the old application endpoints", () => {
    expect(filesContaining("/company/applications")).toEqual([]);
    expect(filesContaining("/coordinator/company-applications")).toEqual([]);
    expect(filesContaining("/student/company/overview")).toEqual([]);
    // Ang lumang API na /student/companies (may Apply) ay hindi na tinatawag; ang /student/companies ay route na
    // lang ng Companies directory (Amendment 1), na gumagamit ng /student/company-directory
    const oldApi = /api\.(get|post|delete|put)\s*(<[^>]*>)?\(\s*["'`]\/student\/companies/;
    expect(Object.entries(sources).filter(([, src]) => oldApi.test(src)).map(([f]) => f)).toEqual([]);
    expect(filesContaining('"/student/companies"').map((f) => f.split("/").pop()).sort()).toEqual(
      ["App.tsx", "AppSidebar.tsx", "directory.ts"]);
  });

  it("no screen links to the Applicants tab or the old skill matches", () => {
    expect(filesContaining("tab=applicants")).toEqual([]);
    expect(filesContaining("ApplicationsTab")).toEqual([]);
    expect(filesContaining("SkillMatches")).toEqual([]);
  });

  it("removes only the application numbers", () => {
    const keys = Object.keys(METRICS);
    expect(keys).not.toContain("todoApplications");
    expect(keys).not.toContain("applications");
    // Ang company requests ay nananatili
    expect(keys).toContain("todoCompanyRequests");
    expect(keys).toContain("companyRequests");
  });

  it("sends old Applicants links to the Students list, not placed", () => {
    expect(oldApplicantsTab("applicants")).toBe(true);
    expect(oldApplicantsTab("applications")).toBe(true);
    expect(oldApplicantsTab("requests")).toBe(false);
    expect(oldApplicantsTab(null)).toBe(false);
    expect(OLD_APPLICANTS_TARGET).toBe("/coordinator/students?placement=unplaced");
  });

  it("tells students the coordinator assigns the company, with no Apply wording", () => {
    const studentScreens = Object.entries(sources).filter(([f]) =>
      /pages\/(StudentHome|student\/Company)\.tsx$/.test(f) || /components\/AppSidebar\.tsx$/.test(f));
    expect(studentScreens).toHaveLength(3);
    for (const [, src] of studentScreens) {
      expect(src).not.toMatch(/Apply to a company|Go to Companies|>\s*Apply\s*<|My applications/);
    }
    const home = studentScreens.find(([f]) => f.endsWith("StudentHome.tsx"))![1];
    expect(home).toContain("Your coordinator will assign your company. Nothing to do here yet.");
  });
});

describe("Batch 19 Amendment 1: students keep a read-only Companies directory", () => {
  it("has a Companies and a My Company menu item for students", () => {
    const sidebar = Object.entries(sources).find(([f]) => f.endsWith("/AppSidebar.tsx"))![1];
    expect(sidebar).toContain('text: "Companies", link: "/student/companies"');
    expect(sidebar).toContain('text: "My Company", link: "/student/company"');
  });

  it("the directory never reads sensitive fields and has no Apply button", () => {
    const files = Object.entries(sources).filter(([f]) =>
      /components\/directory\/|pages\/student\/CompanyDirectory\.tsx$|(^|\/)directory\.ts$/.test(f));
    expect(files.length).toBe(6);
    for (const [file, raw] of files) {
      // Ang mga paliwanag (comment) ay puwedeng bumanggit ng mga ito; ang code ang tinitingnan
      const src = raw.replace(/\/\*[\s\S]*?\*\//g, "").replace(/^\s*\/\/.*$/gm, "").replace(/\{\/\*[\s\S]*?\*\/\}/g, "");
      expect(src, file).not.toMatch(/supervisor|contactNumber|imsup|[^a-z]email|[^a-z]phone|[^a-z]moa|signedMoa|studentName/i);
      expect(src, file).not.toMatch(/>\s*Apply\s*<|\/apply|company\/applications/);
    }
  });
});
