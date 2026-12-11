/**
 * Batch 35: ang mga patakaran ng company import sa browser. Kapareho ito ng backend CompanyImportRules.java; iisang
 * listahan ng kaso ang sinusubok sa dalawa (backend/src/test/resources/company-import-cases.json). Ang server ay
 * sinusuri ulit ang bawat row sa pag-save, kaya ang status dito ay para sa review lang.
 */

export const CHUNK = 50;
export const MAX_ROWS = 500;
export const MAX_CELL = 255;
export const SLOTS_MAX = 500;
export const OTHER_MAX = 100;

export type Status = "READY" | "ATTENTION" | "DUPLICATE" | "EXCLUDED";

export const FIELDS = ["name", "address", "supervisorName", "supervisorPosition", "contactNumber", "nature", "slots",
  "supervisorContact", "supervisorEmail", "moaStart", "moaExpiration"] as const;
export type Field = (typeof FIELDS)[number];
export const REQUIRED_FIELDS: Field[] = ["name", "address"];

export const FIELD_LABELS: Record<Field, string> = {
  name: "Company name",
  address: "Address",
  supervisorName: "Immediate supervisor",
  supervisorPosition: "Position",
  contactNumber: "Company contact number",
  nature: "Nature",
  slots: "Slots",
  supervisorContact: "Supervisor contact number",
  supervisorEmail: "Supervisor email",
  moaStart: "MOA start",
  moaExpiration: "MOA expiration",
};

// ---------------------------------------------------------------- headers

const SYNONYMS: Record<string, Field> = {};
function syn(field: Field, ...names: string[]) {
  for (const n of names) SYNONYMS[headerKey(n)] = field;
}
export function headerKey(h: string | null | undefined) {
  return (h ?? "").toLowerCase().replace(/[^a-z0-9]/g, "");
}
syn("name", "Name of HTE/ Industry Partner", "Name of HTE", "HTE", "Name of HTE / Industry Partner",
  "Host training establishment", "Industry partner", "Company", "Company name", "Name of company", "Name");
syn("address", "Address/Location", "Address", "Location", "Company address");
syn("supervisorName", "Contact Person", "Immediate supervisor", "Supervisor", "Supervisor name", "Name of contact person");
syn("supervisorPosition", "Position", "Designation", "Supervisor position");
syn("contactNumber", "Company contact number", "Contact number", "Contact no", "Contact no.", "Telephone", "Tel no",
  "Tel. no.", "Phone");
syn("nature", "Nature", "Nature of business");
syn("slots", "Slots", "No of slots", "No. of slots", "Number of slots");
syn("supervisorContact", "Supervisor contact number", "Supervisor contact", "Supervisor contact no");
syn("supervisorEmail", "Supervisor email", "Email", "Email address");
// Batch 37 (c): opsyonal na MOA dates (isinusulat sa N/A ng company)
syn("moaStart", "MOA start", "MOA start date", "Start of MOA", "MOA date start");
syn("moaExpiration", "MOA expiration", "MOA expiration date", "MOA expiry", "MOA end", "MOA end date", "End of MOA",
  "Validity", "MOA validity", "Valid until");

export function fieldOf(header: string): Field | null {
  return SYNONYMS[headerKey(header)] ?? null;
}

// ---------------------------------------------------------------- cleaning

const DASH = /(\s*)[\u2010\u2011\u2012\u2013\u2014\u2015\u2212](\s*)/g;
const TRAILING = "/,;:-|";
const BLANKISH = new Set(["n/a", "na", "n.a.", "n.a", "none", "tba", "tbd", "nil"]);

/** trim, iisang espasyo, gitling → "-", walang separator sa dulo. Hindi binabago ang titik o baybay. */
export function clean(v: string | null | undefined): string {
  if (v == null) return "";
  let s = v.replace(/[\u00A0\u2007\u202F]/g, " ").replace(/\uFEFF/g, "");
  s = s.replace(DASH, (_m, a: string, b: string) => (a === "" && b === "" ? "-" : " - "));
  s = s.replace(/\s+/g, " ").trim();
  while (s.length > 0 && TRAILING.includes(s[s.length - 1])) s = s.slice(0, -1).trim();
  return s;
}

/** clean, at "" kapag N/A, none, TBA… */
export function value(v: string | null | undefined): string {
  const s = clean(v);
  return BLANKISH.has(s.toLowerCase()) ? "" : s;
}

export function fold(s: string | null | undefined): string {
  return (s ?? "").normalize("NFD").replace(/\p{M}/gu, "");
}

const NOISE = new Set(["inc", "incorporated", "corp", "corporation", "co", "company", "ltd", "limited", "the", "of",
  "and", "phils", "philippines", "ph"]);

/** Gaya ng CompanyMatch.normalize ng backend */
export function normalizeName(s: string): string {
  const cleaned = s.toLowerCase().replace(/[^a-z0-9 ]/g, " ").replace(/\s+/g, " ").trim();
  const out = cleaned.split(" ").filter((w) => w && !NOISE.has(w));
  return out.length === 0 ? cleaned : out.join(" ");
}

/** Susi ng duplicate (walang tuldik, walang Inc/Corp/The…) */
export function key(name: string | null | undefined): string {
  return normalizeName(fold(name));
}

/** "Parehong pangalan" gaya ng database (case at tuldik ay hindi binibilang) */
export function exactKey(name: string | null | undefined): string {
  return fold(name).toLowerCase().replace(/\s+/g, " ").trim();
}

const OFFICE = new Set(["office", "offices", "department", "dept", "hr", "hrd", "hrmo", "human", "resource", "resources",
  "personnel", "admin", "administration", "administrative", "management", "secretariat", "secretary", "section",
  "division", "unit", "head", "manager", "owner", "proprietor", "incharge", "oic", "staff", "officer", "mayor",
  "principal", "president", "director", "administrator", "supervisor", "chief", "general", "branch", "store",
  "frontdesk", "front", "desk", "reception", "receptionist", "hiring", "recruitment", "team"]);
const FILLER = new Set(["the", "of", "and", "in", "charge", "a", "s"]);

export function notAPerson(name: string): boolean {
  let office = false;
  for (const w of fold(name).toLowerCase().split(/[^a-z]+/)) {
    if (!w) continue;
    if (OFFICE.has(w)) office = true;
    else if (!FILLER.has(w)) return false;
  }
  return office;
}

export function people(name: string): string[] {
  return name.split(/\s*\/\s*/).map((p) => p.trim()).filter(Boolean);
}

export function twoCompanies(name: string): boolean {
  return /\S\s+\/\s+\S/.test(name);
}

const NO_ANGLE = "Don't use < or >.";
const hasAngle = (v: string) => v.includes("<") || v.includes(">");
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const CONTACT_TOO_LONG = "The contact number is too long (max 255 characters).";

/** Gaya ng SupervisorResolver.companyContactProblem */
function contactProblem(raw: string): string | null {
  const c = raw.trim().toLowerCase() === "n/a" ? "" : raw.trim();
  if (hasAngle(c)) return NO_ANGLE;
  if (c.length > MAX_CELL) return CONTACT_TOO_LONG;
  return null;
}

// ---------------------------------------------------------------- check

export interface RuleRow {
  line: number;
  name: string;
  address: string;
  supervisorName: string;
  supervisorPosition: string;
  contactNumber: string;
  natureId: number | null;
  natureText: string;
  natureOther: string;
  slots: string;
  supervisorContact: string;
  supervisorEmail: string;
  keepName: boolean;
  keepSupervisor: boolean;
  allowSimilar: boolean;
  /** Batch 37 (c): opsyonal */
  moaStart?: string;
  moaExpiration?: string;
}

export interface Existing { id: number; name: string; archived: boolean }
export interface Nature { id: number; name: string }
export interface Message { field: string; code: string; text: string }
export interface Checked { line: number; status: Exclude<Status, "EXCLUDED">; messages: Message[] }
/** Status ng isang row sa review (kasama ang Excluded) */
export interface RowState { line: number; status: Status; messages: Message[] }

const isOther = (n: string | undefined) => (n ?? "").trim().toLowerCase() === "other";

export function check(rows: RuleRow[], existing: Existing[], natures: Nature[]): Checked[] {
  const natureById = new Map(natures.map((n) => [n.id, n]));
  const existingByKey = new Map<string, Existing>();
  const existingExact = new Set<string>();
  for (const e of existing) {
    const k = key(e.name);
    const prev = existingByKey.get(k);
    if (k && (!prev || (prev.archived && !e.archived))) existingByKey.set(k, e);
    existingExact.add(exactKey(e.name));
  }
  const seenKey = new Map<string, number>();
  const seenExact = new Set<string>();

  return rows.map((r) => {
    const m: Message[] = [];
    const name = value(r.name), address = value(r.address), sup = value(r.supervisorName);
    const position = value(r.supervisorPosition), contact = value(r.contactNumber), supContact = value(r.supervisorContact);
    const email = value(r.supervisorEmail), slots = value(r.slots);

    if (!name) m.push({ field: "name", code: "NAME_REQUIRED", text: "Enter the company name." });
    else if (name.length > MAX_CELL) m.push({ field: "name", code: "NAME_TOO_LONG", text: "The company name is too long (max 255 characters)." });
    else if (hasAngle(name)) m.push({ field: "name", code: "NAME_ANGLE", text: NO_ANGLE });
    else if (twoCompanies(name) && !r.keepName) {
      m.push({ field: "name", code: "NAME_TWO", text: "Two companies in one row? Split it into two rows, or keep it as one name." });
    }

    if (!address) m.push({ field: "address", code: "ADDRESS_REQUIRED", text: "Enter the address." });
    else if (address.length > MAX_CELL) m.push({ field: "address", code: "ADDRESS_TOO_LONG", text: "The address is too long (max 255 characters)." });
    else if (hasAngle(address)) m.push({ field: "address", code: "ADDRESS_ANGLE", text: NO_ANGLE });

    if (!sup) m.push({ field: "supervisorName", code: "SUPERVISOR_REQUIRED", text: "Enter the immediate supervisor's name." });
    else if (sup.length > MAX_CELL) m.push({ field: "supervisorName", code: "SUPERVISOR_TOO_LONG", text: "The name is too long (max 255 characters)." });
    else if (hasAngle(sup)) m.push({ field: "supervisorName", code: "SUPERVISOR_ANGLE", text: NO_ANGLE });
    else if (people(sup).length > 1) m.push({ field: "supervisorName", code: "SUPERVISOR_TWO", text: "Two names. Choose one." });
    else if (notAPerson(sup) && !r.keepSupervisor) {
      m.push({ field: "supervisorName", code: "SUPERVISOR_NOT_PERSON",
        text: "This looks like an office, not a person. Enter the supervisor's name, or keep it as is." });
    }

    if (hasAngle(position)) m.push({ field: "supervisorPosition", code: "POSITION_ANGLE", text: NO_ANGLE });
    else if (position.length > MAX_CELL) m.push({ field: "supervisorPosition", code: "POSITION_TOO_LONG", text: "The position is too long (max 255 characters)." });
    const cp = contactProblem(contact);
    if (cp) m.push({ field: "contactNumber", code: "CONTACT_INVALID", text: cp });
    const sp = contactProblem(supContact);
    if (sp) m.push({ field: "supervisorContact", code: "SUPERVISOR_CONTACT_INVALID", text: sp });
    if (email && (email.length > MAX_CELL || !EMAIL.test(email))) {
      m.push({ field: "supervisorEmail", code: "EMAIL_INVALID", text: "Enter a valid email address, or leave it blank." });
    }

    if (r.natureId != null) {
      const n = natureById.get(r.natureId);
      if (!n) m.push({ field: "nature", code: "NATURE_UNKNOWN", text: "This nature isn't available. Choose another, or clear it." });
      else if (isOther(n.name)) {
        const other = r.natureOther.trim().replace(/\s+/g, " ");
        if (!other) m.push({ field: "natureOther", code: "NATURE_OTHER_REQUIRED", text: "Please specify the nature of business." });
        else if (other.length > OTHER_MAX) m.push({ field: "natureOther", code: "NATURE_OTHER_TOO_LONG", text: `Keep it under ${OTHER_MAX} characters.` });
      }
    } else if (value(r.natureText)) {
      m.push({ field: "nature", code: "NATURE_UNKNOWN", text: `"${value(r.natureText)}" isn't one of the natures. Choose one, or clear it.` });
    }

    if (slots) {
      const n = /^\d{1,3}$/.test(slots) ? Number(slots) : -1;
      if (n < 1 || n > SLOTS_MAX) m.push({ field: "slots", code: "SLOTS_INVALID", text: "Slots must be a number from 1 to 500, or blank." });
    }

    // Batch 37 (c): MOA dates (hindi hinuhulaan ang 03/04/2026)
    const start = moaDate(r.moaStart, "MOA start date"), end = moaDate(r.moaExpiration, "MOA expiration date");
    if (start.problem) m.push({ field: "moaStart", code: `MOA_START_${start.code}`, text: start.problem });
    if (end.problem) m.push({ field: "moaExpiration", code: `MOA_END_${end.code}`, text: end.problem });
    if (start.iso && end.iso && end.iso < start.iso) {
      m.push({ field: "moaExpiration", code: "MOA_ORDER", text: "The MOA expiration can't be before its start date." });
    }

    let dup: Message | null = null;
    const k = key(name), exact = exactKey(name);
    if (k) {
      const sameExact = existingExact.has(exact) || seenExact.has(exact);
      const e = existingByKey.get(k);
      const earlier = seenKey.get(k);
      if (e || earlier !== undefined) {
        if (r.allowSimilar && !sameExact) dup = null;
        else if (r.allowSimilar) {
          dup = { field: "name", code: "DUP_EXACT", text: `This exact name is already ${existingExact.has(exact) ? "in your list" : "in the file"}, so it can't be added twice.` };
        } else if (e) {
          dup = e.archived
            ? { field: "name", code: "DUP_ARCHIVED", text: `Already in your list (archived): ${e.name}. Restore it instead.` }
            : { field: "name", code: "DUP_EXISTING", text: `Already in your list: ${e.name}.` };
        } else {
          dup = { field: "name", code: "DUP_FILE", text: `Same company as line ${earlier}.` };
        }
      }
      if (!seenKey.has(k)) seenKey.set(k, r.line);
      seenExact.add(exact);
    }
    if (dup) m.unshift(dup);
    const status: Checked["status"] = dup ? "DUPLICATE" : m.length === 0 ? "READY" : "ATTENTION";
    return { line: r.line, status, messages: m };
  });
}

// ---------------------------------------------------------------- Batch 37 (c): MOA dates

export interface MoaDate { iso: string | null; code: string | null; problem: string | null; choices: string[] }

const MONTHS = ["january", "february", "march", "april", "may", "june", "july", "august", "september", "october",
  "november", "december"];

function monthOf(word: string): number {
  const w = word.toLowerCase();
  if (w === "sept") return 9;
  const i = MONTHS.findIndex((m) => w === m || (w.length === 3 && m.startsWith(w)));
  return i + 1;
}

/** yyyy-mm-dd kapag totoong petsa (hal. hindi 2026-02-30) */
function dateOf(y: number, m: number, d: number): string | null {
  const t = new Date(Date.UTC(y, m - 1, d));
  if (t.getUTCFullYear() !== y || t.getUTCMonth() !== m - 1 || t.getUTCDate() !== d) return null;
  return `${String(y).padStart(4, "0")}-${String(m).padStart(2, "0")}-${String(d).padStart(2, "0")}`;
}

const spoken = (iso: string) => {
  const m = MONTHS[Number(iso.slice(5, 7)) - 1];
  return `${m[0].toUpperCase()}${m.slice(1)} ${Number(iso.slice(8, 10))}`;
};

/**
 * Kapareho ng CompanyImportRules.moaDate: yyyy-mm-dd, o may pangalan ng buwan ("March 4, 2026", "4 Mar 2026"). Ang
 * 03/04/2026 ay hindi hinuhulaan; ang choices ay ang mga puwedeng ibig sabihin (para sa "Use …" sa row sheet).
 */
export function moaDate(raw: string | null | undefined, label: string): MoaDate {
  const v = value(raw);
  const none = (code: string, problem: string, choices: string[] = []): MoaDate => ({ iso: null, code, problem, choices });
  if (!v) return { iso: null, code: null, problem: null, choices: [] };
  const low = v.toLowerCase();
  const unreadable = `${label} must look like 2026-10-30.`;
  const okDate = (d: string | null): MoaDate => {
    if (!d) return none("INVALID", unreadable);
    const y = Number(d.slice(0, 4));
    if (y < 2000 || y > 2100) return none("YEAR", `${label} must be between the years 2000 and 2100.`);
    return { iso: d, code: null, problem: null, choices: [] };
  };
  let m = /^(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})$/.exec(low);
  if (m) return okDate(dateOf(Number(m[1]), Number(m[2]), Number(m[3])));
  m = /^([a-z]+)\.?[\s-]+(\d{1,2})(?:st|nd|rd|th)?,?[\s-]+(\d{4})$/.exec(low);
  if (m && monthOf(m[1]) > 0) return okDate(dateOf(Number(m[3]), monthOf(m[1]), Number(m[2])));
  m = /^(\d{1,2})(?:st|nd|rd|th)?[\s-]+(?:of\s+)?([a-z]+)\.?,?[\s-]+(\d{4})$/.exec(low);
  if (m && monthOf(m[2]) > 0) return okDate(dateOf(Number(m[3]), monthOf(m[2]), Number(m[1])));
  m = /^(\d{1,2})[-/.](\d{1,2})[-/.](\d{2}|\d{4})$/.exec(low);
  if (m) {
    const a = Number(m[1]), b = Number(m[2]);
    const y = m[3].length === 2 ? 2000 + Number(m[3]) : Number(m[3]);
    const monthDay = dateOf(y, a, b), dayMonth = dateOf(y, b, a);
    if (monthDay && dayMonth && monthDay !== dayMonth) {
      return none("AMBIGUOUS", `"${v}" could be ${spoken(monthDay)} or ${spoken(dayMonth)}. Write it as ${monthDay} or ${dayMonth}.`,
        [monthDay, dayMonth]);
    }
    const one = monthDay ?? dayMonth;
    if (one) return none("FORMAT", `Write it as ${one} (year-month-day).`, [one]);
  }
  return none("INVALID", unreadable);
}

/** Kung puwedeng "Include" ang Duplicate: iba ang eksaktong pangalan sa lahat (kung hindi, tatanggihan ng server) */
export function canIncludeDuplicate(c: RowState | undefined): boolean {
  return !!c && c.status === "DUPLICATE" && c.messages[0]?.code !== "DUP_EXACT";
}

// ---------------------------------------------------------------- review rows

/** Isang row sa review (nasa memory lang ng browser) */
export interface ReviewRow extends RuleRow {
  id: string;
  /** Mungkahi lang ang natureId (Suggest nature): hindi ise-save hangga't hindi kinukumpirma */
  natureSuggested: boolean;
  excluded: boolean;
}

/** Ang ipinapadala sa server: walang mungkahing hindi pa kinukumpirma */
export function forServer(r: ReviewRow): RuleRow {
  const suggestedOnly = r.natureSuggested && r.natureId != null;
  return {
    line: r.line, name: value(r.name), address: value(r.address), supervisorName: value(r.supervisorName),
    supervisorPosition: value(r.supervisorPosition), contactNumber: value(r.contactNumber),
    natureId: suggestedOnly ? null : r.natureId, natureText: suggestedOnly ? "" : r.natureText,
    natureOther: suggestedOnly ? "" : r.natureOther, slots: value(r.slots), supervisorContact: value(r.supervisorContact),
    supervisorEmail: value(r.supervisorEmail), keepName: r.keepName, keepSupervisor: r.keepSupervisor,
    allowSimilar: r.allowSimilar, moaStart: value(r.moaStart), moaExpiration: value(r.moaExpiration),
  };
}

/** Status ng bawat row (by id): ang Excluded ay hindi kasama sa pagsusuri */
export function statuses(rows: ReviewRow[], existing: Existing[], natures: Nature[]): Map<string, RowState> {
  const included = rows.filter((r) => !r.excluded);
  const checked = check(included.map(forServer), existing, natures);
  const out = new Map<string, RowState>();
  included.forEach((r, i) => out.set(r.id, checked[i]));
  for (const r of rows) if (r.excluded) out.set(r.id, { line: r.line, status: "EXCLUDED", messages: [] });
  return out;
}

export function chunks<T>(list: T[], size: number): T[][] {
  const out: T[][] = [];
  for (let i = 0; i < list.length; i += size) out.push(list.slice(i, i + size));
  return out;
}

// ---------------------------------------------------------------- undo (mga bulk action)

export interface UndoEntry { label: string; before: ReviewRow[]; order: string[] }
export const UNDO_MAX = 20;

/**
 * Inilalapat ang bulk action at itinatala ang dating laman para ma-Undo. Ang `order` ay ang ayos ng lahat ng id
 * (para maibalik ang mga tinanggal: Remove).
 */
export function applyBulk(rows: ReviewRow[], ids: Set<string>, label: string, change: (r: ReviewRow) => ReviewRow | null,
  history: UndoEntry[]): { rows: ReviewRow[]; history: UndoEntry[] } {
  const before = rows.filter((r) => ids.has(r.id));
  const next: ReviewRow[] = [];
  for (const r of rows) {
    if (!ids.has(r.id)) { next.push(r); continue; }
    const c = change(r);
    if (c) next.push(c);
  }
  const entry: UndoEntry = { label, before, order: rows.map((r) => r.id) };
  return { rows: next, history: [...history, entry].slice(-UNDO_MAX) };
}

export function undo(rows: ReviewRow[], history: UndoEntry[]): { rows: ReviewRow[]; history: UndoEntry[] } {
  const last = history[history.length - 1];
  if (!last) return { rows, history };
  const now = new Map(rows.map((r) => [r.id, r]));
  for (const b of last.before) now.set(b.id, b);
  const order = [...last.order, ...rows.map((r) => r.id).filter((id) => !last.order.includes(id))];
  const restored = order.map((id) => now.get(id)).filter((r): r is ReviewRow => !!r);
  return { rows: restored, history: history.slice(0, -1) };
}

// ---------------------------------------------------------------- results CSV

export interface CommitItem { line: number; name: string; result: "CREATED" | "SKIPPED" | "FAILED"; companyId: number | null; reason: string | null }

export const RESULT_HEADERS = ["Line", "Company", "Result", "Reason", "Company ID"];

export function resultRows(items: CommitItem[]): unknown[][] {
  return [...items].sort((a, b) => a.line - b.line)
    .map((i) => [i.line, i.name, i.result, i.reason ?? "", i.companyId ?? ""]);
}
