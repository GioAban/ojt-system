import api from "@/lib/api";
import { downloadFile } from "@/lib/download";
import type { CompanyInfoEditResult, CompanyInfoPage, CompanyInfoSort, CompanyInfoStatus } from "@/types/companyInfo";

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
  status: CompanyInfoStatus;
  sort: CompanyInfoSort;
  dir: "asc" | "desc";
}

function params(p: CompanyInfoQuery) {
  return {
    semesterId: p.semesterId,
    q: p.q || undefined,
    companyId: p.companyId || undefined,
    departmentId: p.departmentId || undefined,
    section: p.section || undefined,
    status: p.status,
    sort: p.sort,
    dir: p.dir,
  };
}

export async function fetchCompanyInfoPage(p: CompanyInfoQuery, page: number, size: number) {
  const res = await api.get<CompanyInfoPage>(`${BASE}/page`, { params: { ...params(p), page, size } });
  return res.data;
}

/** Excel ng mga column na nakikita, sa parehong ayos */
export function exportCompanyInfo(p: CompanyInfoQuery, columns: string[]) {
  return downloadFile(`${BASE}/export.xlsx`, { ...params(p), columns: ["num", ...columns].join(",") }, "company-information.xlsx");
}

export async function patchCompany(companyId: number, field: "address" | "contactNumber" | "location", value: string) {
  return (await api.patch<CompanyInfoEditResult>(`${BASE}/company/${companyId}`, { field, value })).data;
}

/** Supervisor: sa department, o sa immediate supervisor ng company kapag doon galing ang ipinapakita */
export async function patchSupervisor(target: { kind: "company" | "department"; id: number },
  field: "supervisorName" | "supervisorPosition", value: string) {
  const url = target.kind === "company" ? `${BASE}/company/${target.id}/supervisor` : `${BASE}/department/${target.id}`;
  return (await api.patch<CompanyInfoEditResult>(url, { field, value })).data;
}

/** Iisang writer ng training dates sa server (TrainingDatesService): end ≥ start, kasaysayan, log */
export async function patchTrainingPeriod(studentId: number, from: string | null, to: string | null, reason: string | null) {
  return (await api.patch<{ from: string | null; to: string | null }>(`/coordinator/students/${studentId}/training-period`,
    { from, to, reason })).data;
}
