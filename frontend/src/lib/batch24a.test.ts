/// <reference types="node" />
// Batch 24 (commit 1): "Other" na pangalan ng semester, iisang uri ng coordinator, Dashboard ng director.
import { readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { OTHER_MAX, otherNameError, parseSemesterName, semesterNameFrom, TERMS, yearError } from "@/lib/semesterName";
import { roleLabel, senderLabel } from "@/lib/accountLabels";
import { ALL_SEMESTERS_RULE, formatCount, SUMMARY_CARDS } from "@/lib/directorSummary";
import { DirectorDashboard } from "@/components/dashboard/DirectorDashboard";

const SRC = fileURLToPath(new URL("..", import.meta.url));

describe("the Other semester name", () => {
  it("offers Other after the three terms", () => {
    expect(TERMS).toEqual(["1st Semester", "2nd Semester", "Midyear", "Other"]);
  });

  it("builds the full name, trimmed, with the school year", () => {
    expect(semesterNameFrom("Other", "  Summer   Intensive ", "2026")).toBe("Summer Intensive 2026-2027");
    expect(semesterNameFrom("Midyear", "ignored", "2026")).toBe("Midyear 2026-2027");
    expect(semesterNameFrom("Other", "", "2026")).toBeNull();
    expect(semesterNameFrom("Other", "Summer", "20")).toBeNull();
  });

  it("refuses the same cases as the server", () => {
    for (const bad of ["", " ", "A", "x".repeat(OTHER_MAX + 1), "<b>x</b>", "Summer 2024-2025", "Other", "other",
      "1st semester", "MIDYEAR", "Term;drop"]) {
      expect(otherNameError(bad), bad).not.toBeNull();
    }
    for (const ok of ["Summer Intensive", "Term (A) & B / C - D's.", "Ñu", "x".repeat(OTHER_MAX)]) {
      expect(otherNameError(ok), ok).toBeNull();
    }
    expect(otherNameError("1st semester")).toContain("1st Semester");
    expect(yearError("1999")).not.toBeNull();
    expect(yearError("2026")).toBeNull();
  });

  it("opens an existing name on the right term", () => {
    expect(parseSemesterName("Summer Intensive 2025-2026")).toEqual({ term: "Other", otherText: "Summer Intensive", year: "2025" });
    expect(parseSemesterName("2nd Semester 2025-2026")).toEqual({ term: "2nd Semester", otherText: "", year: "2025" });
    expect(parseSemesterName("weird")).toBeNull();
  });

  it("uses the same limits as SemesterNames.java", () => {
    const java = readFileSync(join(SRC, "../../backend/src/main/java/com/iodev/practicum/util/SemesterNames.java"), "utf8");
    expect(java).toContain(`OTHER_MAX = ${OTHER_MAX};`);
    expect(java).toContain("Use letters, numbers, spaces and - ' . ( ) & / only.");
  });
});

describe("one kind of coordinator", () => {
  it("shows friendly role names, never the internal code", () => {
    expect(roleLabel("ADMIN")).toBe("Director");
    expect(roleLabel("COORDINATOR")).toBe("Coordinator");
    expect(roleLabel("STUDENT")).toBe("Student");
    expect(roleLabel(null)).toBe("");
    expect(senderLabel("COORDINATOR_STAFF")).toBe("Coordinator");
    expect(senderLabel("COORDINATOR")).toBe("Coordinator");
  });

  it("has no Admin or Staff label left in the screens", () => {
    const hits: string[] = [];
    const walk = (dir: string) => {
      for (const name of readdirSync(dir)) {
        const p = join(dir, name);
        if (statSync(p).isDirectory()) walk(p);
        else if (/\.tsx$/.test(name)) {
          const text = readFileSync(p, "utf8");
          if (/>\s*(Admin|Staff)\s*</.test(text) || /["'`](Admin|Staff)["'`]/.test(text)) hits.push(p);
        }
      }
    };
    walk(SRC);
    expect(hits).toEqual([]);
  });

  it("the coordinator form has the skills box and no type choice", () => {
    const form = readFileSync(join(SRC, "components/coordinators/CoordinatorFormDialog.tsx"), "utf8");
    expect(form).toContain("Can rename, merge and delete skills");
    expect(form).not.toMatch(/Coordinator type/);
    expect(readFileSync(join(SRC, "pages/admin/Coordinators.tsx"), "utf8")).not.toContain('data-label="Type"');
  });

  it("admin pages show success as a toast", () => {
    for (const f of ["Semesters", "Colleges", "Programs", "Coordinators"]) {
      const text = readFileSync(join(SRC, `pages/admin/${f}.tsx`), "utf8");
      expect(text, f).toContain("notify.success(");
      expect(text, f).not.toMatch(/setNotice\(\{\s*type:\s*"success"/);
    }
  });
});

describe("the director Dashboard", () => {
  it("has exactly the four cards with their rule", () => {
    expect(SUMMARY_CARDS.map((c) => c.title)).toEqual(["Coordinators", "Students", "Companies", "Departments"]);
    expect(SUMMARY_CARDS.filter((c) => c.rule === ALL_SEMESTERS_RULE)).toHaveLength(3);
    expect(formatCount(12345)).toBe("12,345");
  });

  it("starts in the loading state with every card and rule", () => {
    const html = renderToStaticMarkup(createElement(DirectorDashboard));
    for (const c of SUMMARY_CARDS) expect(html).toContain(c.title);
    expect(html).toContain("All semesters, including archived");
    expect(html).toContain('aria-busy="true"');
    expect(html).not.toContain("Recent Activity");
  });
});
