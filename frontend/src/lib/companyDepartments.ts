import type { CompanySlots } from "@/types/company";

/**
 * Batch 17: kailangan lang ang department kapag may totoong department ang company. Ang company na wala ay
 * may nakatagong "N/A" na department sa server (company lang). Kapareho ng CompanyDepartments sa backend.
 */

export const CHOOSE_DEPARTMENT = "Please choose a department.";
export const NO_FREE_SLOTS = "This company has no free slots. Increase the slots in Edit company.";
export const NO_DEPARTMENT_YET = "No department yet";
/** Company information: halaga ng filter na "No department yet" (ci_dept) */
export const NO_DEPARTMENT_YET_FILTER = "0";
export const SLOTS_DEFAULT = 5;
/** Batch 37: 0 ang slots ng company (N/A); hindi Open at hindi Full */
export const NO_SLOTS_YET = "No slots yet";

/** Batch 37: ang teksto ng SlotsMeter; 0 slots at walang student = "No slots yet" (hindi "0/0 placed") */
export function slotsMeterText(filled: number, slots: number): string {
  return slots <= 0 && filled === 0 ? NO_SLOTS_YET : `${filled}/${slots} placed`;
}

/** Ang nakatagong department ng company na walang department (blangko o "N/A") */
export function isPlaceholderDepartment(name: string | null | undefined): boolean {
  const v = (name ?? "").trim();
  return !v || v.toUpperCase() === "N/A";
}

/** Sa screen: ang pangalan, o "—" kapag company lang (ang mga form na pini-print ay "N/A" pa rin) */
export function departmentText(name: string | null | undefined): string {
  return isPlaceholderDepartment(name) ? "—" : (name ?? "").trim();
}

/** "Company – Department", o ang company lang kapag walang department */
export function placementLine(company: string | null | undefined, department: string | null | undefined): string {
  const c = (company ?? "").trim();
  return isPlaceholderDepartment(department) ? c : `${c} – ${(department ?? "").trim()}`;
}

/** Link sa Edit company ng isang company (Host Training Establishments) */
export function editCompanyHref(companyId: number): string {
  return `/coordinator/host-training-establishments?edit=${companyId}`;
}

/** Link sa Company information na naka-filter sa "No department yet" ng isang company */
export function noDepartmentYetHref(companyId: number): string {
  return `/coordinator/students?tab=company-info&ci_company=${companyId}&ci_dept=${NO_DEPARTMENT_YET_FILTER}`;
}

export interface DeployFields {
  /** Ipakita ang Department (may totoong department ang company) */
  showDepartment: boolean;
  /** Itanong ang slots (walang department at wala pang slots ang company) */
  askSlots: boolean;
  /** Walang bakanteng slot (puno o naka-archive ang company lang) */
  full: boolean;
  /** Paliwanag sa ilalim ng Student kapag company lang; null kapag may department */
  note: string | null;
}

/** Aling field ang ipapakita sa Deploy / Assign company dialog */
export function deployFields(hasDepartments: boolean | undefined, slots: CompanySlots | null | undefined): DeployFields {
  if (hasDepartments !== false) return { showDepartment: true, askSlots: false, full: false, note: null };
  if (!slots || !slots.exists) {
    return {
      showDepartment: false, askSlots: true, full: false,
      note: "This company has no departments. The student is placed in the company.",
    };
  }
  const full = slots.archived || slots.filled >= slots.slots;
  return {
    showDepartment: false, askSlots: false, full,
    note: full ? NO_FREE_SLOTS
      : `This company has no departments. The student is placed in the company. Slots: ${slots.filled} of ${slots.slots} used.`,
  };
}

/** Bilang ng slots na tinype (1 hanggang 500); null kapag mali */
export function slotsValue(raw: string): number | null {
  const t = raw.trim();
  if (!/^\d+$/.test(t)) return null;
  const n = Number(t);
  return n >= 1 && n <= 500 ? n : null;
}
