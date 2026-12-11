import { cleanSupervisorText, type SupervisorValue } from "@/lib/company";
import { isPlaceholderDepartment } from "@/lib/companyDepartments";
import type { DepartmentItem, MoaFileItem } from "@/types/company";

/**
 * Batch 37: ang lohika ng buong Edit company (walang React): ang mga department na ipinapakita, ang MOA dates, ang
 * ipinapadala sa PUT /coordinator/companies/{id}, at ang mga teksto. Parehong tuntunin ng server (CompanyManagementController).
 */

export const FILES_AT_ONCE = "Files are uploaded and deleted right away, not when you press Save.";
export const COMPANY_APPROVED = "Approved";
export const COMPANY_APPROVAL_HINT = "Companies you add or import are approved. A company request is approved in the Company requests tab.";
export const ARCHIVE_DEPARTMENT_BLOCKED = (n: number) =>
  `This department still has ${n} student(s) placed. Remove them from the department first.`;
export const KEEP_ONE_ACTIVE = "Keep at least one active department, or choose No.";
export const SAVE_FIRST_TO_ARCHIVE = "Save the department first, then archive it.";
export const MOA_END_BEFORE_START = "The MOA expiration can't be before its start date.";
export const MAX_MOA_FILES = 20;

export const filesCountText = (n: number) => `${n} of ${MAX_MOA_FILES}`;

/** Isang department sa form (id = null kapag bago pa) */
export interface EditDepartment {
  key: string;
  id: number | null;
  name: string;
  slots: string;
  filled: number;
  supervisorOpen: boolean;
  supervisor: SupervisorValue;
  moaStart: string;
  moaExpiration: string;
  approved: boolean;
  archived: boolean;
  /** Naka-archive na noong binuksan (ang "Restore" ay pagbabago) */
  wasArchived: boolean;
  files: MoaFileItem[];
}

/** Ang company-only na bahagi (ang N/A) */
export interface EditNa {
  id: number | null;
  slots: string;
  filled: number;
  moaStart: string;
  moaExpiration: string;
  approved: boolean;
  files: MoaFileItem[];
}

let counter = 0;
export const newKey = () => `d${Date.now().toString(36)}${(counter++).toString(36)}`;

const day = (v: string | null | undefined) => (v ?? "").slice(0, 10);
const approvedStatus = (status: string | null | undefined) => (status ?? "").trim().toUpperCase() === "APPROVED";
const declined = (status: string | null | undefined) => (status ?? "").trim().toUpperCase() === "DECLINED";

/** Ang mga department sa Edit: lahat maliban sa N/A at sa tinanggihang hiling; kasama ang naka-archive (para maibalik) */
export function editableDepartments(departments: DepartmentItem[]): DepartmentItem[] {
  return departments.filter((d) => !isPlaceholderDepartment(d.name) && !declined(d.status))
    .sort((a, b) => Number(a.archived) - Number(b.archived));
}

/** "Does this company have departments?" ay Yes kapag may aktibong department */
export const hasActiveDepartments = (departments: DepartmentItem[]) =>
  editableDepartments(departments).some((d) => !d.archived);

export function departmentFrom(d: DepartmentItem): EditDepartment {
  return {
    key: newKey(), id: d.id, name: d.name ?? "", slots: String(d.slots || 1), filled: d.filled, supervisorOpen: false,
    supervisor: {
      name: cleanSupervisorText(d.supervisorFullname),
      position: cleanSupervisorText(d.supervisorPosition),
      contact: cleanSupervisorText(d.supervisorContactNumber),
      email: cleanSupervisorText(d.supervisorEmail),
    },
    moaStart: day(d.moaStart), moaExpiration: day(d.moaExpiration),
    approved: approvedStatus(d.status), archived: d.archived, wasArchived: d.archived, files: d.moaFiles ?? [],
  };
}

export const blankDepartment = (): EditDepartment => ({
  key: newKey(), id: null, name: "", slots: "1", filled: 0, supervisorOpen: false,
  supervisor: { name: "", position: "", contact: "", email: "" },
  moaStart: "", moaExpiration: "", approved: true, archived: false, wasArchived: false, files: [],
});

/** Ang N/A ng company (ang aktibo muna); slots na 0 ay blangko ("No slots yet") */
export function naFrom(departments: DepartmentItem[]): EditNa {
  const na = departments.find((d) => isPlaceholderDepartment(d.name) && !d.archived)
    ?? departments.find((d) => isPlaceholderDepartment(d.name)) ?? null;
  return {
    id: na?.id ?? null, slots: na?.slots ? String(na.slots) : "", filled: na?.filled ?? 0,
    moaStart: day(na?.moaStart), moaExpiration: day(na?.moaExpiration),
    approved: na ? approvedStatus(na.status) : true, files: na?.moaFiles ?? [],
  };
}

/** Q9: may MOA ang N/A na maaaring ilipat kapag naging Yes */
export const naHasMoa = (na: EditNa) => Boolean(na.moaStart || na.moaExpiration || na.files.length > 0);

export function moveQuestion(na: EditNa, target: string): string {
  const parts: string[] = [];
  if (na.moaStart || na.moaExpiration) parts.push("the MOA dates");
  if (na.files.length > 0) parts.push(`${na.files.length} signed MOA ${na.files.length === 1 ? "file" : "files"}`);
  return `Move ${parts.join(" and ")} to ${target.trim() || "the first department"}?`;
}

/** Parehong mensahe ng server (parseDate): 2000 hanggang 2100, hindi bago ang katapusan sa simula */
export function moaErrors(start: string, end: string): { start?: string; end?: string } {
  const out: { start?: string; end?: string } = {};
  const check = (v: string, label: string) => {
    if (!v) return undefined;
    if (!/^\d{4}-\d{2}-\d{2}$/.test(v) || Number.isNaN(Date.parse(`${v}T00:00:00Z`))) return `${label} must look like 2026-10-30.`;
    const y = Number(v.slice(0, 4));
    if (y < 2000 || y > 2100) return `${label} must be between the years 2000 and 2100.`;
    return undefined;
  };
  const s = check(start, "MOA start date");
  const e = check(end, "MOA expiration date");
  if (s) out.start = s;
  if (e) out.end = e;
  if (!s && !e && start && end && end < start) out.end = MOA_END_BEFORE_START;
  return out;
}

export type ApprovalValue = "APPROVED" | "PENDING";
export const approvalOf = (approved: boolean): ApprovalValue => (approved ? "APPROVED" : "PENDING");

/** Ang bahagi ng payload para sa mga department at sa N/A (ang iba ay gaya ng dati) */
export function departmentsPayload(hasDepartments: boolean, rows: EditDepartment[], na: EditNa, moveNaMoa: boolean) {
  if (hasDepartments) {
    return {
      hasDepartments: true,
      naSlots: null,
      moveNaMoa,
      departments: rows.map((r) => ({
        id: r.id,
        name: r.name.trim(),
        slots: Number(r.slots),
        supervisorFullname: r.supervisor.name.trim(),
        supervisorPosition: r.supervisor.position.trim(),
        supervisorContactNumber: r.supervisor.contact.trim(),
        supervisorEmail: r.supervisor.email.trim(),
        // "" = burahin (ang null ay "hindi binago" sa server)
        moaStart: r.moaStart,
        moaExpiration: r.moaExpiration,
        status: approvalOf(r.approved),
        archived: r.archived,
      })),
    };
  }
  return {
    hasDepartments: false,
    naSlots: na.slots.trim() ? Number(na.slots) : null,
    naMoaStart: na.moaStart,
    naMoaExpiration: na.moaExpiration,
    naStatus: approvalOf(na.approved),
    moveNaMoa: false,
    departments: [],
  };
}
