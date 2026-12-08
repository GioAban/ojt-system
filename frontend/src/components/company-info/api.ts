import api from "@/lib/api";
import { downloadFile } from "@/lib/download";
import type { CompanyInfoEditResult, CompanyInfoPage, CompanyInfoStatus } from "@/types/companyInfo";
import type { AddressInput, AddressView } from "@/lib/address";

/**
 * Lahat ng tawag ng Company information sa iisang lugar (Students at Tracking ay iisang component).
 * Parehong endpoint ng Batch 11; walang bagong endpoint.
 */
const BASE = "/coordinator/tracking/company-info";

export interface CompanyInfoQuery {
  semesterId: number;
  q?: string;
  companyId?: string;
  departmentId?: string;
  section?: string;
  /** Batch 16: Subject code filter (ang section ay ang Course code) */
  subjectCode?: string;
  status: CompanyInfoStatus;
  /** Batch 13: "name:asc" o "company:asc,started:desc" */
  sort: string;
  group: string;
}

function params(p: CompanyInfoQuery) {
  return {
    semesterId: p.semesterId,
    q: p.q || undefined,
    companyId: p.companyId || undefined,
    departmentId: p.departmentId || undefined,
    section: p.section || undefined,
    subjectCode: p.subjectCode || undefined,
    status: p.status,
    sort: p.sort,
    group: p.group === "none" ? undefined : p.group,
  };
}

export async function fetchCompanyInfoPage(p: CompanyInfoQuery, page: number, size: number) {
  const res = await api.get<CompanyInfoPage>(`${BASE}/page`, { params: { ...params(p), page, size } });
  return res.data;
}

/** Excel o CSV (Batch 13) ng mga column na nakikita, sa parehong ayos; all = lahat ng column (CSV) */
export function exportCompanyInfo(p: CompanyInfoQuery, columns: string[], format: "xlsx" | "csv" = "xlsx", all = false) {
  return downloadFile(`${BASE}/export.${format}`,
    { ...params(p), columns: ["num", ...columns].join(","), scope: all ? "all" : undefined }, `company-information.${format}`);
}

/** Batch 13: previous = ang nakita ng user; 409 STALE kapag iba na sa system */
export async function patchCompany(companyId: number, field: "address" | "contactNumber" | "location", value: string,
  previous?: string | null) {
  return (await api.patch<CompanyInfoEditResult>(`${BASE}/company/${companyId}`, { field, value, previous: previous ?? "" })).data;
}

/** Batch 29: ang address form ng company (Company information at ang Company & department list) */
export interface CompanyAddressResult {
  value: string;
  location: string | null;
  affected: number;
  addressParts: AddressView | null;
}

export async function patchCompanyAddress(companyId: number,
  payload: { address: string | null; addressParts: AddressInput | null; previous: string }) {
  return (await api.patch<CompanyAddressResult>(`${BASE}/company/${companyId}/address`, payload)).data;
}

/** Supervisor: sa department, o sa immediate supervisor ng company kapag doon galing ang ipinapakita */
export async function patchSupervisor(target: { kind: "company" | "department"; id: number },
  field: "supervisorName" | "supervisorPosition", value: string, previous?: string | null) {
  const url = target.kind === "company" ? `${BASE}/company/${target.id}/supervisor` : `${BASE}/department/${target.id}`;
  return (await api.patch<CompanyInfoEditResult>(url, { field, value, previous: previous ?? "" })).data;
}

/** Batch 13: required hours ng isang student; hours = null → ibalik sa program. previous = ang nakita */
export async function patchRequiredHours(studentId: number, hours: number | null, previous: number | null) {
  return (await api.patch<{ hours: number | null; source: "program" | "custom" | null; programHours: number | null }>(
    `/coordinator/students/${studentId}/required-hours`, { hours, previous })).data;
}

/** Iisang writer ng training dates sa server (TrainingDatesService): end ≥ start, kasaysayan, log */
export async function patchTrainingPeriod(studentId: number, from: string | null, to: string | null, reason: string | null) {
  return (await api.patch<{ from: string | null; to: string | null }>(`/coordinator/students/${studentId}/training-period`,
    { from, to, reason })).data;
}
