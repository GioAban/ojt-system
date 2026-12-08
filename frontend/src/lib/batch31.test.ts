import { beforeEach, describe, expect, it, vi } from "vitest";

const calls: { method: string; url: string; body?: unknown }[] = [];
let deleteResult: { fileDeleted?: boolean } = { fileDeleted: true };
vi.mock("@/lib/api", () => ({
  default: {
    delete: vi.fn(async (url: string) => {
      calls.push({ method: "delete", url });
      return { data: deleteResult };
    }),
    patch: vi.fn(async (url: string, body: unknown) => {
      calls.push({ method: "patch", url, body });
      return { data: {} };
    }),
    post: vi.fn(async (url: string, body: unknown, config?: { onUploadProgress?: (e: { loaded: number; total?: number }) => void }) => {
      calls.push({ method: "post", url, body });
      config?.onUploadProgress?.({ loaded: 50, total: 100 });
      config?.onUploadProgress?.({ loaded: 100, total: 100 });
      return { data: [] };
    }),
  },
}));

import { pickFiles, uploadPercent, MAX_FILE_BYTES } from "@/lib/files";
import {
  CREATED_FIX_TEXT,
  PERIOD_CATEGORIES,
  REMOVED_LATER_TEXT,
  categoryLabel,
  defaultCategory,
  displayName,
  periodFilesBase,
  periodFilesProblem,
  periodUploadForm,
  savePeriodFiles,
  titleProblem,
  type PendingPeriodFile,
} from "@/lib/periodFiles";

/**
 * Batch 31: mga file ng coordinator sa weekly report period at DTR month. Pareho ang mga tuntunin ng requirement
 * attachments (uri, 20 MB, 10 bawat upload, 20 sa kabuuan); may title at uri ang bawat file. Gawa-gawang file lang.
 */
const sources = import.meta.glob<string>(
  [
    "../components/requirements/AttachmentPicker.tsx",
    "../components/requirements/PeriodFilesSection.tsx",
    "../components/requirements/RequirementFormDialog.tsx",
    "../components/requirements/EditRequirementDialog.tsx",
    "../components/tracking/AddWeekDialog.tsx",
    "../components/tracking/AddMonthDialog.tsx",
    "../pages/student/Work.tsx",
  ],
  { query: "?raw", import: "default", eager: true },
);
const src = (name: string) => {
  const key = Object.keys(sources).find((k) => k.endsWith(name));
  if (!key) throw new Error(`missing ${name}`);
  return sources[key];
};

const file = (name: string, size = 10) => new File([new Uint8Array(size)], name);
const pending = (name: string, title = "", category: PendingPeriodFile["category"] = "DTR_FORM"): PendingPeriodFile => ({
  key: name,
  file: file(name),
  title,
  category,
});

beforeEach(() => {
  calls.length = 0;
  deleteResult = { fileDeleted: true };
});

describe("Batch 31: picking files uses the same checks as requirement attachments", () => {
  it("refuses other types and files over 20 MB, skips duplicates and respects the room left", () => {
    const big = { name: "big.pdf", size: MAX_FILE_BYTES + 1 } as File;
    const r = pickFiles([file("setup.exe"), big, file("a.pdf"), file("a.pdf"), file("b.docx")], [], 10, "LIMIT");
    expect(r.accepted.map((f) => f.name)).toEqual(["a.pdf", "b.docx"]);
    expect(r.problems).toEqual(['"setup.exe" isn\'t an allowed file type.', '"big.pdf" is larger than 20 MB.']);

    const already = pickFiles([file("a.pdf")], [{ name: "a.pdf", size: 10 }], 10, "LIMIT");
    expect(already.accepted).toEqual([]);
    expect(already.problems).toEqual([]);

    const full = pickFiles([file("x.pdf"), file("y.pdf"), file("z.pdf")], [], 2, "LIMIT");
    expect(full.accepted.map((f) => f.name)).toEqual(["x.pdf", "y.pdf"]);
    expect(full.problems).toEqual(["LIMIT"]);
    expect(pickFiles([file("x.pdf")], [], -3, "LIMIT").accepted).toEqual([]);
  });

  it("the upload progress is a whole percent, or null when the size is unknown", () => {
    expect(uploadPercent(0, 200)).toBe(0);
    expect(uploadPercent(50, 200)).toBe(25);
    expect(uploadPercent(250, 200)).toBe(100);
    expect(uploadPercent(10, undefined)).toBeNull();
    expect(uploadPercent(10, 0)).toBeNull();
  });
});

describe("Batch 31: title and kind", () => {
  it("defaults the kind to the period's own form and names every kind", () => {
    expect(defaultCategory("weekly")).toBe("WEEKLY_REPORT_FORM");
    expect(defaultCategory("dtr")).toBe("DTR_FORM");
    expect(PERIOD_CATEGORIES.map((c) => c.value)).toEqual([
      "WEEKLY_REPORT_FORM",
      "DTR_FORM",
      "MIDTERM_EVALUATION_FORM",
      "FINAL_EVALUATION_FORM",
      "OTHER",
    ]);
    expect(categoryLabel("MIDTERM_EVALUATION_FORM")).toBe("Midterm evaluation form");
    expect(categoryLabel("SOMETHING")).toBe("Other");
    expect(categoryLabel(null)).toBe("Other");
  });

  it("checks the title like the server: optional, up to 120 characters, no < or >", () => {
    expect(titleProblem("")).toBeNull();
    expect(titleProblem("Weekly report form")).toBeNull();
    expect(titleProblem("x".repeat(120))).toBeNull();
    expect(titleProblem("x".repeat(121))).toBe("The title is too long (max 120 characters).");
    expect(titleProblem("<b>form</b>")).toBe("Don't use < or > in the title.");
    expect(displayName({ title: "  DTR form  ", name: "blank.pdf" })).toBe("DTR form");
    expect(displayName({ title: " ", name: "blank.pdf" })).toBe("blank.pdf");
  });

  it("names the file with the problem before anything is sent", () => {
    const changes = { removedIds: [], edits: {}, pending: [pending("ok.pdf"), pending("bad.pdf", "a<b")] };
    expect(periodFilesProblem(changes, [])).toBe('"bad.pdf": Don\'t use < or > in the title.');
    const edit = { removedIds: [], edits: { 7: { title: "x".repeat(121), category: "OTHER" } }, pending: [] };
    expect(periodFilesProblem(edit, [{ id: 7, kind: "FILE", name: "old.pdf", url: null, size: 1, contentType: null, title: null, category: "OTHER" }]))
      .toBe('"old.pdf": The title is too long (max 120 characters).');
    expect(periodFilesProblem({ removedIds: [], edits: {}, pending: [pending("ok.pdf")] }, [])).toBeNull();
  });
});

describe("Batch 31: saving the files of a period", () => {
  it("sends the files with their title and kind in the same order", async () => {
    const form = periodUploadForm([pending("a.pdf", " Weekly form ", "WEEKLY_REPORT_FORM"), pending("b.pdf")]);
    expect(form.getAll("files").map((f) => (f as File).name)).toEqual(["a.pdf", "b.pdf"]);
    expect(JSON.parse(String(form.get("meta")))).toEqual([
      { title: "Weekly form", category: "WEEKLY_REPORT_FORM" },
      { title: null, category: "DTR_FORM" },
    ]);
  });

  it("removes, renames, then uploads with progress, and reports a file left for later", async () => {
    const progress: (number | null)[] = [];
    const removed: number[] = [];
    let uploaded = false;
    deleteResult = { fileDeleted: false };
    const later = await savePeriodFiles(
      "dtr",
      9,
      { removedIds: [3], edits: { 4: { title: " New title ", category: "OTHER" } }, pending: [pending("c.pdf")] },
      {
        onRemoved: (id) => removed.push(id),
        onEdited: () => {},
        onUploaded: () => {
          uploaded = true;
        },
        onProgress: (p) => progress.push(p),
      },
    );
    expect(periodFilesBase("dtr", 9)).toBe("/coordinator/requirements/dtr/9/materials");
    expect(calls.map((c) => `${c.method} ${c.url}`)).toEqual([
      "delete /coordinator/requirements/dtr/9/materials/3",
      "patch /coordinator/requirements/dtr/9/materials/4",
      "post /coordinator/requirements/dtr/9/materials",
    ]);
    expect(calls[1].body).toEqual({ title: "New title", category: "OTHER" });
    expect(progress).toEqual([0, 50, 100, null]);
    expect(removed).toEqual([3]);
    expect(uploaded).toBe(true);
    expect(later).toBe(true);
    expect(REMOVED_LATER_TEXT).toBe("Removed. The stored file will be cleaned up later.");
  });

  it("sends nothing when nothing changed", async () => {
    const later = await savePeriodFiles("weekly", 1, { removedIds: [], edits: {}, pending: [] }, {
      onRemoved: () => {},
      onEdited: () => {},
      onUploaded: () => {},
      onProgress: () => {},
    });
    expect(calls).toEqual([]);
    expect(later).toBe(false);
  });
});

describe("Batch 31: the screens", () => {
  it("every place that creates or edits a period offers the optional files", () => {
    for (const name of ["RequirementFormDialog.tsx", "EditRequirementDialog.tsx", "AddWeekDialog.tsx", "AddMonthDialog.tsx"]) {
      expect(src(name), name).toContain("<PeriodFilesSection");
    }
    // nagawa na pero pumalya ang file: hindi na uulitin ang paggawa
    expect(CREATED_FIX_TEXT).toBe("The period was created. Fix this and press Save again to finish the files.");
    for (const name of ["RequirementFormDialog.tsx", "AddWeekDialog.tsx", "AddMonthDialog.tsx"]) {
      expect(src(name), name).toContain("CREATED_FIX_TEXT");
    }
  });

  it("period files are files only, collapsed until asked for, with a title and kind per file", () => {
    const section = src("PeriodFilesSection.tsx");
    expect(section).toContain("allowLinks={false}");
    expect(section).toContain("Add files (optional)");
    expect(section).toContain("Title (optional)");
    expect(section).toContain("Kind");
    const picker = src("AttachmentPicker.tsx");
    expect(picker).toContain("{allowLinks && (");
    expect(picker).toContain("<Progress");
  });

  it("requirement attachments also show upload progress", () => {
    expect(src("RequirementFormDialog.tsx")).toContain("onUploadProgress");
  });

  it("students see the period's files under their own heading; the old template stays", () => {
    const work = src("Work.tsx");
    expect(work).toContain("Files from your coordinator");
    expect(work).toContain("data.templateName &&");
  });
});
