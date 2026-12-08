/// <reference types="node" />
// Batch 26: "Course code" → "Course" (label lang; walang binagong pangalan sa loob ng code o sa database).
import { readFileSync, readdirSync, statSync } from "node:fs";
import { join, relative, sep } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import { editedDetail } from "@/lib/accountHistory";
import { GROUP_BY_OPTIONS, LIST_TEMPLATES, templateColumns } from "@/lib/listTemplates";
import { IMPORT_FIELDS } from "@/lib/studentImport";
import { courseCodeError } from "@/lib/students";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");

function sources(dir: string): string[] {
  return readdirSync(dir).flatMap((name) => {
    const p = join(dir, name);
    if (statSync(p).isDirectory()) return sources(p);
    return /\.(ts|tsx)$/.test(name) && !/\.test\.tsx?$/.test(name) ? [p] : [];
  });
}

/** Tinatanggal ang mga comment (// … at /* … *\/, pati {/* … *\/} sa JSX); ang mga string at JSX text ay naiiwan */
function withoutComments(code: string): string {
  return code.replace(/\/\*[\s\S]*?\*\//g, "").replace(/(^|[\s;{}(),])\/\/.*$/gm, "$1");
}

/** Ang isang file na sadyang may "course code": ang pagsasalin ng lumang Account history */
const ALLOWED = new Set(["lib/accountHistory.ts"]);

describe('no visible "Course code" left', () => {
  it("appears nowhere as visible text in frontend/src (comments, tests and code names excluded)", () => {
    const hits: string[] = [];
    for (const file of sources(SRC)) {
      const rel = relative(SRC, file).split(sep).join("/");
      if (ALLOWED.has(rel)) continue;
      withoutComments(readFileSync(file, "utf8")).split("\n").forEach((line, i) => {
        // May espasyo o gitling: "Course code", "COURSE CODE", "course-codes"; ang courseCode / COURSE_CODE ay pangalan sa code
        if (/\bcourse[ -]codes?\b/i.test(line)) hits.push(`${rel}:${i + 1}: ${line.trim()}`);
      });
    }
    expect(hits).toEqual([]);
  });

  it("the scan itself finds the old label in a string and ignores comments and code names", () => {
    expect(/\bcourse[ -]codes?\b/i.test(withoutComments('const a = "All course codes";'))).toBe(true);
    expect(/\bcourse[ -]codes?\b/i.test(withoutComments("<TableHead>Course code</TableHead>"))).toBe(true);
    expect(/\bcourse[ -]codes?\b/i.test(withoutComments("// Course code dito\n/** Course code */ {/* Course code */}"))).toBe(false);
    expect(/\bcourse[ -]codes?\b/i.test(withoutComments("const courseCodes = COURSE_CODE.test(x);"))).toBe(false);
  });
});

describe("the new labels", () => {
  it("Account history: the student's own change, and old bulk rows shown with the new word (no data rewrite)", () => {
    expect(read("components/students/AccountPanel.tsx")).toMatch(/COURSE_CODE_CHANGED: "Changed their course"/);
    expect(read("components/students/AccountPanel.tsx")).toMatch(/\(\{editedDetail\(e\.detail\)\}\)/);
    expect(editedDetail("course code, subject code, year")).toBe("course, subject code, year");
    expect(editedDetail("Course code")).toBe("Course");
    expect(editedDetail("COURSE CODE, year")).toBe("Course, year");
    // Hindi ginagalaw ang ibang laman
    expect(editedDetail("course")).toBe("course");
    expect(editedDetail("subject code, year")).toBe("subject code, year");
    expect(editedDetail("Account reset to Not registered")).toBe("Account reset to Not registered");
  });

  it("the import check screen, the results CSV and the messages say Course", () => {
    expect(IMPORT_FIELDS.find((f) => f.key === "course")?.label).toBe("Course");
    expect(read("pages/coordinator/StudentImport.tsx")).toMatch(/<TableHead>Course<\/TableHead>/);
    expect(read("components/students/import/ImportParts.tsx")).toMatch(/\{ key: "course", label: "Course",/);
    expect(courseCodeError("X".repeat(51))).toMatch(/^Course is too long/);
  });

  it("Students list, drawer, bulk action, filters and the student Profile", () => {
    expect(read("components/students/listColumns.ts")).toMatch(/\{ key: "course", label: "Course",/);
    expect(read("components/students/StudentDrawer.tsx")).toMatch(/<EditItem label="Course">/);
    expect(read("components/students/StudentBulkBar.tsx")).toMatch(/fields: "Change course \/ subject code \/ year"/);
    expect(read("pages/coordinator/Students.tsx")).toMatch(/>All courses</);
    expect(read("pages/coordinator/Analytics.tsx")).toMatch(/>All courses</);
    expect(read("pages/Profile.tsx")).toMatch(/\{ key: "course", label: "Course", required: true/);
    // Ang Subject code ay hindi binago
    expect(read("components/students/StudentBulkBar.tsx")).toMatch(/subject code/);
  });

  it("printable lists: COURSE for the student's course, PROGRAM for the program code, never two columns with one header", () => {
    const all = new Map(LIST_TEMPLATES.flatMap((t) => templateColumns(t)).map((c) => [c.key, c]));
    expect(all.get("section")?.label).toBe("COURSE");
    expect(all.get("program")?.label).toBe("PROGRAM");
    for (const t of LIST_TEMPLATES) {
      const labels = templateColumns(t).map((c) => c.label);
      expect(new Set(labels).size, t).toBe(labels.length);
    }
    expect(GROUP_BY_OPTIONS.find((o) => o.value === "section")?.label).toBe("Course");
  });
});
