import { toCsv } from "@/lib/safeCsv";

/** Batch 16: mga uri at pantulong ng pag-import ng listahan ng klase (ang server ang tunay na sumusuri) */

/** Ang Subject code ng klase sa unang hakbang (kailangan); kapareho ng tuntunin ng backend */
export const SUBJECT_REQUIRED = "Please type the subject code first.";

export const IMPORT_FIELDS = [
  { key: "studentNumber", label: "Student ID", required: true },
  { key: "lastname", label: "Last name", required: true },
  { key: "firstname", label: "First name", required: true },
  { key: "middleName", label: "Middle name / MI", required: false },
  { key: "gender", label: "Gender", required: true },
  // Batch 16: opsyonal ang Course code (blangko = code ng program); ang Subject code ng file ay pumapalit sa nasa unang hakbang
  { key: "course", label: "Course code", required: false },
  { key: "subjectCode", label: "Subject code", required: false },
  { key: "year", label: "Year", required: false },
  { key: "email", label: "Email", required: false },
  { key: "contact", label: "Contact", required: false },
] as const;

export type ImportField = (typeof IMPORT_FIELDS)[number]["key"];
export type Mapping = Partial<Record<ImportField, number>>;

export interface ReadRow {
  line: number;
  cells: string[];
}

export interface ReadResult {
  fileName: string;
  sheetName: string | null;
  headers: string[];
  rows: ReadRow[];
  mapping: Mapping;
  unmatched: string[];
  needsMapping: boolean;
  ansi: boolean;
  fileWarning: string | null;
}

export type ImportRow = { line: number } & Record<ImportField, string>;

export interface Message {
  field: string;
  level: "ERROR" | "WARNING";
  text: string;
}

export interface CheckedRow {
  line: number;
  values: Record<string, string | null>;
  status: "OK" | "WARNING" | "ERROR";
  messages: Message[];
}

export interface CheckResult {
  rows: CheckedRow[];
  counts: { ok: number; warning: number; error: number };
  defaultCourse: string | null;
}

export interface CommitItem {
  line: number;
  studentNumber: string;
  name: string;
  /** Batch 16: ang na-save (o ise-save) na Course code at Subject code */
  course?: string | null;
  subjectCode?: string | null;
  result: "CREATED" | "SKIPPED" | "FAILED";
  studentId: number | null;
  reason: string | null;
}

export interface CommitResult {
  results: CommitItem[];
  created: number;
  skipped: number;
  failed: number;
  rule: string;
  example: string;
  expiresAt: string;
}

export const CHUNK = 50;

export function missingRequired(mapping: Mapping): string[] {
  return IMPORT_FIELDS.filter((f) => f.required && mapping[f.key] === undefined).map((f) => f.label);
}

/** Mga row ayon sa mapping (ang column na hindi naka-map ay walang laman) */
export function rowsFromRead(read: ReadResult, mapping: Mapping): ImportRow[] {
  return read.rows.map((r) => {
    const row = { line: r.line } as ImportRow;
    for (const f of IMPORT_FIELDS) {
      const i = mapping[f.key];
      row[f.key] = i === undefined ? "" : (r.cells[i] ?? "");
    }
    return row;
  });
}

/** Hinahati sa mga chunk na tig-CHUNK (bawat isa ay sariling request) */
export function chunks<T>(items: T[], size = CHUNK): T[][] {
  const out: T[][] = [];
  for (let i = 0; i < items.length; i += size) out.push(items.slice(i, i + size));
  return out;
}

/** CSV ng resulta: walang password kailanman */
export function resultCsv(rows: ImportRow[], results: CommitItem[]): string {
  const byLine = new Map(rows.map((r) => [r.line, r]));
  return toCsv(
    ["Row", "Student ID", "Last name", "First name", "Course code", "Subject code", "Result", "Reason"],
    results.map((r) => {
      const src = byLine.get(r.line);
      return [r.line, r.studentNumber, src?.lastname ?? "", src?.firstname ?? "", r.course ?? src?.course ?? "",
        r.subjectCode ?? src?.subjectCode ?? "",
        r.result === "CREATED" ? "Created" : r.result === "SKIPPED" ? "Skipped" : "Failed", r.reason ?? ""];
    }),
  );
}

/** Mensaheng ipapadala sa GC ng klase (English at Filipino); ang tuntunin lang, walang totoong password */
export function classMessage(signInUrl: string, expiresAt: string) {
  return [
    "Your OJT System account is ready.",
    `1. Go to ${signInUrl}`,
    "2. Sign in with your Student ID.",
    "3. Your temporary password is your Student ID + the first letter of your first name + the first letter of your last name, in capital letters.",
    "   Example: 2021-00123 + Juan + Dela Cruz = 2021-00123JD",
    "4. Choose your own password and add your email. You can also add your contact number.",
    `The temporary password works until ${expiresAt}. If it doesn't work, message me.`,
    "",
    "Handa na ang account mo sa OJT System.",
    "Mag-sign in gamit ang Student ID mo. Ang pansamantalang password ay ang Student ID mo + unang letra ng first name + unang letra ng last name, malalaking titik (halimbawa: 2021-00123JD). Pagkatapos, gumawa ng sariling password.",
  ].join("\n");
}
