/**
 * Batch 19: Companies directory ng student (basa lang). Ang hugis ay galing sa StudentDirectoryDtos sa server:
 * walang supervisor, contact, email, telepono, MOA o pangalan ng ibang student. Huwag magdagdag dito ng ganoong
 * field; ang server ang nagpapasya kung ano ang puwedeng makita.
 */

export type Availability = "OPEN" | "ALMOST_FULL" | "FULL" | "NO_SLOTS";

/**
 * Amendment 2: antas ng tugma ng skills, kinukuwenta sa server para sa student na tumitingin lang (SkillMatch).
 * Wala ang mga field ng tugma kapag walang skills ang student o ang company.
 */
export type MatchLevel = "NONE" | "SOME" | "GOOD" | "STRONG";

export interface DirectoryDepartment {
  id: number;
  name: string;
  slots: number;
  filled: number;
  open: number;
  availability: Availability;
  matchedSkills?: string[];
  matchLevel?: MatchLevel;
  /** Ang iisang department na mas tugma kaysa sa iba */
  bestMatch?: boolean;
}

export interface DirectoryCompany {
  id: number;
  name: string;
  initials: string;
  industry: string | null;
  address: string | null;
  location: string | null;
  description: string | null;
  skills: string[];
  partner: boolean;
  slots: number;
  filled: number;
  open: number;
  availability: Availability;
  /** Walang laman kapag company lang (walang department) */
  departments: DirectoryDepartment[];
  matchedSkills?: string[];
  matchLevel?: MatchLevel;
  /** GOOD o STRONG at may bakanteng slot */
  recommended?: boolean;
}

export interface DirectoryList {
  semester: string | null;
  updatedAt: string;
  /** Kung may skills ang student (para sa paalala); wala sa lumang naka-save na kopya */
  hasSkills?: boolean;
  companies: DirectoryCompany[];
}

export const DIRECTORY_PATH = "/student/company-directory";
export const DIRECTORY_ROUTE = "/student/companies";
export const JOIN_NOTE = "Want to join this company? Talk to your coordinator. They place students.";
export const SKILLS_HINT = "Add your skills in your profile to see companies that match you.";
export const MATCH_NOTE = "Matches are suggestions based on skills. Your coordinator decides placements.";
/** Ang Skills section ng Profile (kapareho ng link ng dilaw na paalala sa Home) */
export const PROFILE_SKILLS = "/profile#skills";

export type SortKey = "best" | "open" | "name" | "slots";
export const SORTS: { value: SortKey; label: string }[] = [
  { value: "best", label: "Best match" },
  { value: "open", label: "Most open slots" },
  { value: "name", label: "Name (A to Z)" },
  { value: "slots", label: "Most slots" },
];

/** Ang "Best match" ay para lang sa student na may skills */
export const sortsFor = (hasSkills: boolean) => (hasSkills ? SORTS : SORTS.filter((s) => s.value !== "best"));

/** May skills: Best match; wala: bakanteng slots, saka pangalan */
export const defaultSort = (hasSkills: boolean): SortKey => (hasSkills ? "best" : "open");

export const MATCH_LABEL: Record<MatchLevel, string> = {
  NONE: "No match",
  SOME: "Some match",
  GOOD: "Good match",
  STRONG: "Strong match",
};

/** Mas mataas = mas tugma; ang walang tugma at ang walang skills ay pareho (walang parusa), gaya ng sa server */
export function matchRank(level: MatchLevel | undefined) {
  return level === "STRONG" ? 3 : level === "GOOD" ? 2 : level === "SOME" ? 1 : 0;
}

/** Skills na hinahanap ng company na wala pa sa student ("Also helpful"); walang laman kapag walang tugma-info */
export function alsoHelpful(c: DirectoryCompany): string[] {
  if (!c.matchedSkills) return [];
  const have = new Set(c.matchedSkills);
  return c.skills.filter((s) => !have.has(s));
}

export interface Filters {
  search: string;
  openOnly: boolean;
  /** "Recommended only" (Amendment 2) */
  recommendedOnly: boolean;
  /** "" = lahat */
  industry: string;
  sort: SortKey;
}

export const NO_FILTERS: Filters = { search: "", openOnly: false, recommendedOnly: false, industry: "", sort: "open" };

export function hasFilters(f: Filters) {
  return f.search.trim() !== "" || f.openOnly || f.recommendedOnly || f.industry !== "";
}

/** Ang mensahe kapag walang lumabas */
export function emptyText(f: Filters): string {
  if (f.recommendedOnly && f.search.trim() === "" && !f.openOnly && f.industry === "") {
    return "No recommended companies right now. Turn off Recommended only to see all companies.";
  }
  return "No companies match your search.";
}

const byName = (a: DirectoryCompany, b: DirectoryCompany) =>
  a.name.localeCompare(b.name, undefined, { sensitivity: "base" });

/** Hinahanap sa pangalan ng company at ng mga department; walang pakialam sa malaki/maliit na titik */
export function applyFilters(list: DirectoryCompany[], f: Filters): DirectoryCompany[] {
  const q = f.search.trim().toLowerCase();
  const out = list.filter((c) => {
    if (f.openOnly && c.open <= 0) return false;
    if (f.recommendedOnly && !c.recommended) return false;
    if (f.industry && (c.industry ?? "") !== f.industry) return false;
    if (!q) return true;
    return c.name.toLowerCase().includes(q) || c.departments.some((d) => d.name.toLowerCase().includes(q));
  });
  const sorted = [...out];
  if (f.sort === "name") sorted.sort(byName);
  else if (f.sort === "slots") sorted.sort((a, b) => b.slots - a.slots || byName(a, b));
  // Best match: antas ng tugma, saka bakanteng slots, saka pangalan (kapareho ng server)
  else if (f.sort === "best")
    sorted.sort((a, b) => matchRank(b.matchLevel) - matchRank(a.matchLevel) || b.open - a.open || byName(a, b));
  else sorted.sort((a, b) => b.open - a.open || byName(a, b));
  return sorted;
}

/** Mga industry na nasa listahan (para sa Select), naka-ayos */
export function industries(list: DirectoryCompany[]): string[] {
  return [...new Set(list.map((c) => c.industry).filter((x): x is string => !!x))].sort((a, b) =>
    a.localeCompare(b, undefined, { sensitivity: "base" }),
  );
}

export const AVAILABILITY_LABEL: Record<Availability, string> = {
  OPEN: "Open",
  ALMOST_FULL: "Almost full",
  FULL: "Full",
  NO_SLOTS: "No slots yet",
};

/** "3 of 5 slots open"; "No slots yet" kapag walang slots */
export function slotsText(open: number, slots: number, withWord = true) {
  if (slots <= 0) return "No slots yet";
  return `${open} of ${slots} ${withWord ? (slots === 1 ? "slot " : "slots ") : ""}open`;
}

/** Ilang porsyento ang napuno (para sa Progress bar) */
export function filledPercent(slots: number, filled: number) {
  if (slots <= 0) return 0;
  return Math.min(100, Math.round((Math.min(filled, slots) / slots) * 100));
}

/** Ang unang `max` na pangalan at ilan pa ("+2 more") */
export function chips(names: string[], max = 3): { shown: string[]; more: number } {
  return { shown: names.slice(0, max), more: Math.max(0, names.length - max) };
}

/** "Last updated 2 hours ago" mula sa oras ng naka-save na kopya (offline) */
export function lastUpdated(cachedAt: number, now = Date.now()): string {
  const mins = Math.max(0, Math.round((now - cachedAt) / 60000));
  if (mins < 1) return "Last updated just now";
  if (mins < 60) return `Last updated ${mins} minute${mins === 1 ? "" : "s"} ago`;
  const hours = Math.round(mins / 60);
  if (hours < 24) return `Last updated ${hours} hour${hours === 1 ? "" : "s"} ago`;
  const days = Math.round(hours / 24);
  return `Last updated ${days} day${days === 1 ? "" : "s"} ago`;
}

/** "12 companies · 7 with open slots" */
export function summary(shown: DirectoryCompany[]) {
  const open = shown.filter((c) => c.open > 0).length;
  return `${shown.length} ${shown.length === 1 ? "company" : "companies"} · ${open} with open slots`;
}
