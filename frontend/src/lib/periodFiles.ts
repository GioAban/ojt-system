import api from "@/lib/api";
import { uploadPercent } from "@/lib/files";

/**
 * Batch 31: mga file ng coordinator sa isang weekly report period o DTR month (hal. Weekly report form, DTR form).
 * Opsyonal; nakikita ng mga student na nakakakita ng period (Deployed o Completed).
 */
export type PeriodType = "weekly" | "dtr";

export const PERIOD_CATEGORIES = [
  { value: "WEEKLY_REPORT_FORM", label: "Weekly report form" },
  { value: "DTR_FORM", label: "DTR form" },
  { value: "MIDTERM_EVALUATION_FORM", label: "Midterm evaluation form" },
  { value: "FINAL_EVALUATION_FORM", label: "Final evaluation form" },
  { value: "OTHER", label: "Other" },
] as const;

export type PeriodCategory = (typeof PERIOD_CATEGORIES)[number]["value"];

export const PERIOD_FILES_MAX = 20;
export const PERIOD_TITLE_MAX = 120;

export function defaultCategory(type: PeriodType): PeriodCategory {
  return type === "weekly" ? "WEEKLY_REPORT_FORM" : "DTR_FORM";
}

export function categoryLabel(value: string | null | undefined) {
  return PERIOD_CATEGORIES.find((c) => c.value === value)?.label ?? "Other";
}

/** Kapareho ng server: hanggang 120 na titik, walang < o > */
export function titleProblem(title: string) {
  const t = title.trim();
  if (t.length > PERIOD_TITLE_MAX) return `The title is too long (max ${PERIOD_TITLE_MAX} characters).`;
  if (/[<>]/.test(t)) return "Don't use < or > in the title.";
  return null;
}

/** Ang pangalang ipinapakita: ang title kung mayroon, kung wala ang pangalan ng file */
export function displayName(m: { title?: string | null; name: string }) {
  return m.title && m.title.trim() ? m.title.trim() : m.name;
}

export function periodFilesBase(type: PeriodType, id: number) {
  return `/coordinator/requirements/${type}/${id}/materials`;
}

/** Bagong file na hindi pa nase-save */
export interface PendingPeriodFile {
  key: string;
  file: File;
  title: string;
  category: PeriodCategory;
}

export interface PeriodMaterial {
  id: number;
  kind: "FILE" | "LINK";
  name: string;
  url: string | null;
  size: number | null;
  contentType: string | null;
  title: string | null;
  category: string | null;
}

export interface PeriodFilesList {
  items: PeriodMaterial[];
  template: { name: string; url: string | null } | null;
  maxFiles: number;
}

/** Ang laman ng FormData: "files" at isang "meta" na JSON na kapareho ang ayos */
export function periodUploadForm(pending: PendingPeriodFile[]) {
  const form = new FormData();
  pending.forEach((p) => form.append("files", p.file));
  form.append(
    "meta",
    JSON.stringify(pending.map((p) => ({ title: p.title.trim() || null, category: p.category }))),
  );
  return form;
}

export interface PeriodFileChanges {
  removedIds: number[];
  edits: Record<number, { title: string; category: string }>;
  pending: PendingPeriodFile[];
}

export function hasPeriodFileChanges(c: PeriodFileChanges) {
  return c.removedIds.length > 0 || Object.keys(c.edits).length > 0 || c.pending.length > 0;
}

/** Unang problema sa mga title (para hindi na ipadala) */
export function periodFilesProblem(c: PeriodFileChanges, existing: PeriodMaterial[]) {
  for (const p of c.pending) {
    const problem = titleProblem(p.title);
    if (problem) return `"${p.file.name}": ${problem}`;
  }
  for (const [id, e] of Object.entries(c.edits)) {
    const problem = titleProblem(e.title);
    if (problem) {
      const name = existing.find((m) => m.id === Number(id))?.name ?? "A file";
      return `"${name}": ${problem}`;
    }
  }
  return null;
}

/**
 * Sine-save ang mga pagbabago sa period: alisin, palitan ang title/uri, at i-upload ang mga bago (may progress).
 * Tumatawag ng `done` pagkatapos ng bawat hakbang para hindi na ulitin kapag pinindot ulit ang Save.
 * @return true kung may file na lilinisin pa mamaya (hindi agad nabura sa server)
 */
export async function savePeriodFiles(
  type: PeriodType,
  id: number,
  c: PeriodFileChanges,
  hooks: {
    onRemoved: (id: number) => void;
    onEdited: (id: number) => void;
    onUploaded: () => void;
    onProgress: (percent: number | null) => void;
  },
) {
  const base = periodFilesBase(type, id);
  let later = false;
  for (const mid of c.removedIds) {
    const res = await api.delete<{ fileDeleted?: boolean }>(`${base}/${mid}`);
    if (res.data && res.data.fileDeleted === false) later = true;
    hooks.onRemoved(mid);
  }
  for (const [mid, e] of Object.entries(c.edits)) {
    await api.patch(`${base}/${mid}`, { title: e.title.trim() || null, category: e.category });
    hooks.onEdited(Number(mid));
  }
  if (c.pending.length > 0) {
    hooks.onProgress(0);
    try {
      await api.post(base, periodUploadForm(c.pending), {
        onUploadProgress: (ev) => hooks.onProgress(uploadPercent(ev.loaded, ev.total)),
      });
    } finally {
      hooks.onProgress(null);
    }
    hooks.onUploaded();
  }
  return later;
}

export const CREATED_FIX_TEXT = "The period was created. Fix this and press Save again to finish the files.";
export const REMOVED_LATER_TEXT = "Removed. The stored file will be cleaned up later.";
