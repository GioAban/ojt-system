/**
 * Batch 24: "Reset data" ng isang semester (director lang). Ang mga salita at maliliit na tuntunin ng dialog, hiwalay
 * para masubukan. Ang server din ang nagsusuri ng salitang RESET (400 kapag iba; walang nabubura).
 */

export const RESET_WORD = "RESET";

export interface ResetCount {
  label: string;
  count: number;
}

export interface LastReset {
  id: number;
  status: string;
  directorName: string | null;
  finishedAt: string | null;
  filesFailed: number;
}

export interface ResetPreview {
  semesterId: number;
  semesterName: string;
  isDefault: boolean;
  isArchived: boolean;
  counts: ResetCount[];
  files: number;
  studentsWithFiles: number;
  lastReset: LastReset | null;
}

export interface ResetResult {
  resetId: number;
  status: "DONE" | "FILES_PENDING" | string;
  semesterName: string;
  counts: ResetCount[];
  filesTotal: number;
  filesDeleted: number;
  filesFailed: number;
}

/** Isang reset sa listahan (GET /director/semesters/resets) */
export interface ResetItem {
  id: number;
  semesterId: number;
  semesterName: string;
  status: string;
  directorName: string | null;
  startedAt: string | null;
  finishedAt: string | null;
  filesTotal: number;
  filesFailed: number;
}

export const RESET_COPY = {
  menu: "Reset data…",
  title: (name: string) => `Reset data of ${name}?`,
  intro: "These records of this semester will be deleted:",
  builtIns: "The built-in requirements (like the evaluations) are created again, empty.",
  cannotUndo: "This cannot be undone.",
  kept: "Coordinator accounts, other semesters and the semester itself are kept.",
  backupTitle: "Take a backup first.",
  backup: "Ask whoever runs the server to back up the database before you continue.",
  confirmLabel: "Type RESET to confirm",
  confirmHint: "Capital letters, exactly as shown.",
  button: "Reset data",
  running: "Resetting…",
  runningNote: "Please keep this page open. This can take a minute.",
};

/** Eksaktong RESET lang (malaking titik, walang espasyo): pareho ng server */
export function canConfirm(word: string): boolean {
  return word === RESET_WORD;
}

/** Ang mensahe sa ilalim ng field (wala habang wala pang tina-type) */
export function confirmError(word: string): string | undefined {
  if (word === "" || canConfirm(word)) return undefined;
  if (word.trim().toUpperCase() === RESET_WORD) return "Type RESET in capital letters, with no spaces.";
  return undefined;
}

/**
 * Mga dagdag na pulang linya (Batch 24 dagdag na kahilingan 6): kapag default ang semester, o may mga student na
 * may naipasang file.
 */
export function extraWarnings(p: Pick<ResetPreview, "isDefault" | "studentsWithFiles">): string[] {
  const out: string[] = [];
  if (p.isDefault) {
    out.push("This is the default semester. Coordinators and students open it first.");
  }
  if (p.studentsWithFiles > 0) {
    out.push(
      `${plural(p.studentsWithFiles, "student has", "students have")} submitted files. Their files will be deleted too.`,
    );
  }
  return out;
}

/** "Stored files (N)" kasama sa listahan */
export function previewLines(p: Pick<ResetPreview, "counts" | "files">): ResetCount[] {
  return [...p.counts, { label: "Stored files", count: p.files }];
}

export function isEmptyPreview(p: Pick<ResetPreview, "counts" | "files">): boolean {
  return p.files === 0 && p.counts.every((c) => c.count === 0);
}

/** Ang toast pagkatapos */
export function resultMessage(r: ResetResult): string {
  const students = r.counts.find((c) => c.label.startsWith("Students"))?.count ?? 0;
  const others = r.counts.filter((c) => !c.label.startsWith("Students")).reduce((n, c) => n + c.count, 0);
  const parts = plural(students, "student", "students");
  return others > 0
    ? `Reset done: ${parts} and ${plural(others, "other record", "other records")} deleted.`
    : `Reset done: ${parts} deleted.`;
}

/** Ang paalala sa Semesters page para sa mga file na hindi nabura */
export function filesPendingText(item: Pick<ResetItem, "filesFailed" | "semesterName">): string {
  return `${plural(item.filesFailed, "file", "files")} from the reset of ${item.semesterName} couldn't be deleted.`;
}

export function pendingResets(items: ResetItem[]): ResetItem[] {
  return items.filter((i) => i.status === "FILES_PENDING" && i.filesFailed > 0);
}

/** Ang pinakahuling natapos na reset ng bawat semester */
export function lastResetBySemester(items: ResetItem[]): Map<number, ResetItem> {
  const out = new Map<number, ResetItem>();
  for (const i of items) {
    if (i.status === "RUNNING" || i.status === "FAILED" || i.status === "INTERRUPTED") continue;
    const prev = out.get(i.semesterId);
    if (!prev || i.id > prev.id) out.set(i.semesterId, i);
  }
  return out;
}

export function lastResetText(item: Pick<ResetItem, "finishedAt" | "directorName">): string {
  const when = item.finishedAt
    ? new Date(item.finishedAt).toLocaleDateString("en-PH", { year: "numeric", month: "short", day: "numeric" })
    : "unknown date";
  return `Last reset: ${when}${item.directorName ? ` by ${item.directorName}` : ""}`;
}

function plural(n: number, one: string, many: string): string {
  return `${n.toLocaleString("en-PH")} ${n === 1 ? one : many}`;
}
