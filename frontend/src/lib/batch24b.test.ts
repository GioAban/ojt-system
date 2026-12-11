/// <reference types="node" />
// Batch 24 (commit 2): ang naka-archive na semester ay read-only. Gawa-gawang datos lang.
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import {
  ARCHIVED_DRAFT,
  ARCHIVED_STUDENT,
  ARCHIVED_TITLE,
  isArchivedError,
  switcherGroups,
} from "@/lib/archivedSemester";
import { ArchivedSemesterNotice } from "@/components/ArchivedSemesterNotice";
import type { Semester } from "@/types/semester";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");

const sem = (id: number, name: string, extra: Partial<Semester> = {}): Semester => ({
  id, semester: name, isDefault: false, isArchived: false, createdAt: null, updatedAt: null, ...extra,
});

describe("the semester switcher", () => {
  it("lists active semesters first and archived ones in their own marked group", () => {
    const g = switcherGroups(
      [sem(1, "1st Semester 2091-2092", { isDefault: true }), sem(2, "Summer Intensive 2091-2092")],
      [sem(3, "2nd Semester 2090-2091", { isArchived: true })],
    );
    expect(g.active.map((o) => o.label)).toEqual(["1st Semester 2091-2092 (default)", "Summer Intensive 2091-2092"]);
    expect(g.archived).toEqual([{ id: 3, label: "2nd Semester 2090-2091 (archived)" }]);
    expect(read("components/SemesterSwitcher.tsx")).toContain('label="Archived semesters"');
  });

  it("keeps archived semesters selectable instead of hiding them", () => {
    const provider = read("contexts/SemesterProvider.tsx");
    expect(provider).not.toContain("res.data.filter((s) => !s.isArchived)");
    expect(provider).toContain("readOnly: Boolean(semester?.isArchived)");
  });
});

describe("the archived banner", () => {
  it("tells a coordinator they can view and export", () => {
    const html = renderToStaticMarkup(createElement(ArchivedSemesterNotice, { role: "COORDINATOR" }));
    expect(html).toContain(ARCHIVED_TITLE);
    expect(html).toContain("view and export");
    expect(html).toContain('role="status"');
  });

  it("tells a student they can view and download", () => {
    const html = renderToStaticMarkup(createElement(ArchivedSemesterNotice, { role: "STUDENT" }));
    expect(html.replace(/&#x27;/g, "'")).toContain(ARCHIVED_STUDENT);
  });

  it("is shown by the page layout", () => {
    expect(read("components/DashboardLayout.tsx")).toContain("<ArchivedSemesterBanner />");
  });
});

describe("the server's archived answer", () => {
  const err = (status: number, data: unknown) => ({ response: { status, data } });

  it("is recognised only for 409 SEMESTER_ARCHIVED", () => {
    expect(isArchivedError(err(409, { code: "SEMESTER_ARCHIVED", message: "x" }))).toBe(true);
    expect(isArchivedError(err(409, "Checked by your coordinator"))).toBe(false);
    expect(isArchivedError(err(400, { code: "SEMESTER_ARCHIVED" }))).toBe(false);
    expect(isArchivedError(null)).toBe(false);
    expect(isArchivedError(new Error("offline"))).toBe(false);
  });

  it("is final for every draft: no retry, the copy stays on the device", () => {
    for (const f of ["components/weekly/WeeklyReportEditor.tsx", "components/dtr/DtrEditor.tsx", "hooks/useReportDraft.ts"]) {
      const text = read(f);
      expect(text, f).toContain("isArchivedError(err)");
      expect(text, f).toContain("ARCHIVED_DRAFT");
    }
    expect(ARCHIVED_DRAFT).toContain("can't be sent");
  });
});

describe("the main write buttons", () => {
  it("are disabled with a reason in an archived semester", () => {
    const files: Record<string, number> = {
      "pages/coordinator/Students.tsx": 2,
      "pages/coordinator/Announcements.tsx": 1,
      "pages/coordinator/HostTraining.tsx": 2, // Batch 35: pati ang Import
      "pages/coordinator/Tracking.tsx": 1,
      "components/companies/CompanyListing.tsx": 1,
      "pages/student/Work.tsx": 4,
    };
    for (const [f, n] of Object.entries(files)) {
      const hits = read(f).match(/title=\{readOnly \? ARCHIVED_TOOLTIP : undefined\}/g) ?? [];
      expect(hits.length, f).toBe(n);
    }
  });

  it("the director's menu says Unarchive", () => {
    const page = read("pages/admin/Semesters.tsx");
    expect(page).toContain("Unarchive");
    expect(page).not.toMatch(/>\s*Restore\s*</);
  });
});
