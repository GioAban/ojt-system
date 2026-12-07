import type { StudentRow } from "@/types/students";
import type { SortKey } from "@/hooks/useTableView";
import { ACCOUNT_STATE_LABEL, accountStateOf } from "@/lib/accountState";
import { contactsOf, joinContacts } from "@/lib/contactNumbers";
import { departmentText } from "@/lib/companyDepartments";
import { formatLongDate } from "@/lib/dates";
import { formatHoursValue } from "@/lib/requiredHours";
import { moaLabel } from "@/lib/moa";
import { VERIFICATION_LABEL } from "@/lib/verification";
import { STUDENT_COLUMNS, STUDENT_LOCKED, studentColumn, type StudentColumnKey } from "@/components/students/listColumns";

/**
 * Batch 18: lohika ng Students list na walang React (ayos, search, mga linya ng card sa phone, body ng export).
 */

/** Teksto ng isang cell (para sa search, card at sa mga read-only na cell). "" kapag walang laman. */
export function cellText(s: StudentRow, key: StudentColumnKey): string {
  switch (key) {
    case "num": return "";
    case "studentNumber": return s.studentNumber ?? "";
    case "lastname": return s.lastname ?? "";
    case "firstname": return s.firstname ?? "";
    case "middleInitial": return s.middleInitial ?? "";
    case "gender": return s.gender ?? "";
    case "course": return s.subjectCode ?? "";
    case "ojtSubjectCode": return s.ojtSubjectCode ?? "";
    case "year": return s.year ?? "";
    case "email": return s.email ?? "";
    case "contacts": return joinContacts(contactsOf(s)) ?? "";
    case "birthday": return s.birthday ? formatLongDate(s.birthday) : "";
    case "address": return s.address ?? "";
    case "company": return s.companyName ?? "";
    case "department": {
      if (!s.companyName) return "";
      const d = departmentText(s.departmentName);
      return d === "—" ? "" : d;
    }
    case "status": return s.status ?? "";
    case "moa": return s.moaState ? moaLabel(s.moaDaysLeft ?? null, s.moaState) : "";
    case "account": return ACCOUNT_STATE_LABEL[accountStateOf(s)];
    case "setupCompletedAt": return s.setupCompletedAt ? formatLongDate(s.setupCompletedAt) : "";
    case "passwordExpiresAt": return s.passwordExpiresAt ? formatLongDate(s.passwordExpiresAt) : "";
    case "archived": return s.archived ? "Archived" : "";
    case "verificationStatus": return s.verification?.status ? VERIFICATION_LABEL[s.verification.status] : "";
    case "verifiedAt": return s.verification?.verifiedAt ? formatLongDate(s.verification.verifiedAt) : "";
    case "verifiedBy": return s.verification?.verifiedBy ?? "";
    case "verifyLinkSentAt": {
      const v = s.verification;
      if (!v?.linkSentAt) return v?.linkProblem === "NOT_SENT" ? "Couldn't be sent" : "";
      const problem = v.linkProblem === "NOT_SENT" ? " · couldn't be sent" : v.linkProblem === "NOT_ME" ? " · not their email" : "";
      return formatLongDate(v.linkSentAt) + problem;
    }
    case "startDate": return s.startDate ? formatLongDate(s.startDate) : "";
    case "endDate": return s.endDate ? formatLongDate(s.endDate) : "";
    case "deployedAt": return s.deployedAt ? formatLongDate(s.deployedAt) : "";
    case "requiredHours": return formatHoursValue(s.requiredHours) ?? "";
    case "renderedHours": return s.companyName || s.renderedHours ? formatHoursValue(s.renderedHours ?? 0) ?? "" : "";
    case "hoursProgress": return s.hoursProgress == null ? "" : `${s.hoursProgress}%`;
    case "requirements":
      return s.requirementsTotal == null ? "" : `${s.requirementsDone ?? 0} / ${s.requirementsTotal}`;
  }
}

/** Halaga para sa ayos: null = walang laman (laging nasa huli) */
export function sortValue(s: StudentRow, key: StudentColumnKey): string | number | null {
  const col = studentColumn(key);
  switch (key) {
    case "birthday": return iso(s.birthday);
    case "setupCompletedAt": return iso(s.setupCompletedAt);
    case "passwordExpiresAt": return iso(s.passwordExpiresAt);
    case "verifiedAt": return iso(s.verification?.verifiedAt);
    case "verifyLinkSentAt": return s.verification?.linkSentAt ? s.verification.linkSentAt.slice(0, 16) : null;
    case "startDate": return iso(s.startDate);
    case "endDate": return iso(s.endDate);
    case "deployedAt": return s.deployedAt ? s.deployedAt.slice(0, 16) : null;
    case "requiredHours": return s.requiredHours ?? null;
    case "renderedHours": return s.companyName || s.renderedHours ? s.renderedHours ?? 0 : null;
    case "hoursProgress": return s.hoursProgress ?? null;
    case "requirements":
      return s.requirementsTotal ? (s.requirementsDone ?? 0) / s.requirementsTotal : s.requirementsTotal === 0 ? 0 : null;
    default: {
      if (col?.kind === "number") return null;
      const t = cellText(s, key).trim().replace(/\s+/g, " ").toLowerCase();
      return t === "" ? null : t;
    }
  }
}

function iso(v: string | null | undefined) {
  return v && v.length >= 10 ? v.slice(0, 10) : null;
}

const collator = new Intl.Collator("en", { sensitivity: "base", numeric: true });

function compareValues(a: string | number | null, b: string | number | null, desc: boolean): number {
  // Ang walang laman ay laging nasa huli, anuman ang direksyon
  if (a === null || b === null) return a === b ? 0 : a === null ? 1 : -1;
  const c = typeof a === "number" && typeof b === "number" ? a - b : collator.compare(String(a), String(b));
  return desc ? -c : c;
}

/** Ayos (hanggang dalawang susi), saka apelyido, pangalan at id para hindi gumalaw ang pahina */
export function sortStudents(rows: StudentRow[], keys: SortKey[]): StudentRow[] {
  const valid = keys.filter((k) => studentColumn(k.field)?.sortable);
  return [...rows].sort((a, b) => {
    for (const k of valid) {
      const c = compareValues(sortValue(a, k.field as StudentColumnKey), sortValue(b, k.field as StudentColumnKey), k.desc);
      if (c !== 0) return c;
    }
    return collator.compare(a.lastname ?? "", b.lastname ?? "")
      || collator.compare(a.firstname ?? "", b.firstname ?? "")
      || a.id - b.id;
  });
}

/** Laging hinahanap (kapareho ng dati bago ang Batch 18) */
function baseSearch(s: StudentRow): string[] {
  return [s.studentNumber, s.lastname, s.firstname, s.subjectCode, s.ojtSubjectCode ?? "", s.email ?? "",
    ...contactsOf(s), s.companyName ?? "", s.address ?? ""];
}

/** Search: ang dating mga field, at ang teksto ng mga nakikitang column na puwedeng hanapin */
export function matchesSearch(s: StudentRow, q: string, shown: StudentColumnKey[]): boolean {
  const needle = q.trim().toLowerCase();
  if (!needle) return true;
  const extra = shown.filter((k) => studentColumn(k)?.searchable).map((k) => cellText(s, k));
  return [...baseSearch(s), ...extra].filter(Boolean).join(" ").toLowerCase().includes(needle);
}

/** Laging nasa card sa phone (pangalan, Student ID, Course code, status at badge): hindi inuulit sa mga linya */
const ON_CARD: StudentColumnKey[] = ["num", "studentNumber", "lastname", "firstname", "middleInitial", "course", "status", "account"];

/** Ang unang tatlong piniling column na wala pa sa card */
export function cardColumns(hidden: Set<string>, max = 3): StudentColumnKey[] {
  return STUDENT_COLUMNS
    .filter((c) => !ON_CARD.includes(c.key) && !hidden.has(c.key))
    .slice(0, max)
    .map((c) => c.key);
}

/** Mga nakikitang column, sa ayos ng catalog (laging kasama ang Student ID at Name) */
export function visibleColumns(hidden: Set<string>): StudentColumnKey[] {
  return STUDENT_COLUMNS.filter((c) => STUDENT_LOCKED.includes(c.key) || !hidden.has(c.key)).map((c) => c.key);
}

/** Body ng POST /student-management/export: ang mga row ng filter sa ayos ng screen, at ang mga column */
export function exportBody(semesterId: number, rows: StudentRow[], shown: StudentColumnKey[], all: boolean,
  format: "xlsx" | "csv") {
  return { semesterId, ids: rows.map((r) => r.id), columns: all ? ["all"] : shown, format };
}

/**
 * Sagot ng isang edit (walang requirements): pinapanatili ang dating requirements at ang mga field na wala sa
 * lumang sagot, para hindi mawala ang mga column habang nag-e-edit.
 */
export function mergeRow(old: StudentRow | undefined, next: StudentRow): StudentRow {
  if (!old) return next;
  const merged: StudentRow = { ...old, ...next };
  if (next.requirementsTotal == null) {
    merged.requirementsDone = old.requirementsDone;
    merged.requirementsTotal = old.requirementsTotal;
  }
  return merged;
}
