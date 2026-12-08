/**
 * Batch 24: ang pangalan ng semester. Iisang string pa rin ang naka-imbak ("1st Semester 2025-2026"); ang "Other"
 * ay "<sariling teksto> 2025-2026". Parehong tuntunin ng SemesterNames.java sa server.
 */
export const STANDARD_TERMS = ["1st Semester", "2nd Semester", "Midyear"] as const;
export type Term = (typeof STANDARD_TERMS)[number] | "Other";
export const TERMS: Term[] = [...STANDARD_TERMS, "Other"];
export const OTHER_MIN = 2;
export const OTHER_MAX = 40;

const ALLOWED = /^[\p{L}\p{N} \-'.()&/]+$/u;
const YEAR_INSIDE = /\d{4}\s*[-–]\s*\d{4}/;

export function normalizeName(raw: string) {
  return raw.trim().replace(/\s+/g, " ");
}

function standardTerm(text: string) {
  const t = normalizeName(text).toLowerCase();
  return STANDARD_TERMS.find((s) => s.toLowerCase() === t) ?? null;
}

/** Ang mali sa teksto ng "Other" (null kung tama) */
export function otherNameError(raw: string): string | null {
  const t = normalizeName(raw);
  if (!t) return "Type a name for this semester.";
  if (t.length < OTHER_MIN) return `The name is too short (at least ${OTHER_MIN} characters).`;
  if (t.length > OTHER_MAX) return `The name is too long (up to ${OTHER_MAX} characters).`;
  if (YEAR_INSIDE.test(t)) return "Leave the school year out; it is added from the start year.";
  if (!ALLOWED.test(t)) return "Use letters, numbers, spaces and - ' . ( ) & / only.";
  const std = standardTerm(t);
  if (std) return `Choose "${std}" instead of Other.`;
  if (t.toLowerCase() === "other") return 'Type the name of the semester, not "Other".';
  return null;
}

export function yearError(year: string): string | null {
  const n = Number(year);
  return /^\d{4}$/.test(year) && n >= 2000 && n <= 2100 ? null : "Enter a valid start year (2000–2100).";
}

/** Ang buong pangalan mula sa form, o null kung may mali */
export function semesterNameFrom(term: Term, otherText: string, year: string): string | null {
  if (yearError(year)) return null;
  const n = Number(year);
  const label = term === "Other" ? normalizeName(otherText) : term;
  if (term === "Other" && otherNameError(otherText)) return null;
  return `${label} ${n}-${n + 1}`;
}

/** "Summer Intensive 2025-2026" → { term: "Other", otherText: "Summer Intensive", year: "2025" } */
export function parseSemesterName(name: string | undefined | null): { term: Term; otherText: string; year: string } | null {
  const m = /^(.+) (\d{4})-(\d{4})$/.exec(normalizeName(name ?? ""));
  if (!m) return null;
  const std = standardTerm(m[1]);
  return std ? { term: std, otherText: "", year: m[2] } : { term: "Other", otherText: m[1], year: m[2] };
}
