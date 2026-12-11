import api from "@/lib/api";
import { downloadFile, downloadPost } from "@/lib/download";
import type { NatureChange } from "@/lib/companyBulk";
import type { BulkItemsResult } from "@/types/students";
import type { ListingApproval, ListingMoa, ListingPage, ListingSlots, ListingStatus } from "@/types/companyListing";

/** Batch 13: lahat ng tawag ng Company & department list */
const BASE = "/coordinator/companies/listing";

export interface ListingQuery {
  semesterId: number;
  q?: string;
  status: ListingStatus;
  natureId?: string;
  approval: ListingApproval;
  slots: ListingSlots;
  /** "company:asc,department:asc" */
  sort: string;
  group: string;
  duplicates: boolean;
  /** Batch 14: "expiring" | "expired" (aktibo lang) */
  moa?: ListingMoa;
}

function params(p: ListingQuery) {
  return {
    semesterId: p.semesterId,
    q: p.q || undefined,
    status: p.status,
    natureId: p.natureId || undefined,
    approval: p.approval,
    slots: p.slots,
    sort: p.sort || undefined,
    group: p.group,
    duplicates: p.duplicates || undefined,
    moa: p.moa && p.moa !== "all" ? p.moa : undefined,
  };
}

export async function fetchListingPage(p: ListingQuery, page: number, size: number) {
  return (await api.get<ListingPage>(BASE, { params: { ...params(p), page, size } })).data;
}

export type CellTarget = "company" | "companySupervisor" | "department";

/** Isang cell; ang `previous` ay ang nakita ng user (409 STALE kapag iba na sa system) */
export async function patchListingCell(target: CellTarget, id: number, field: string, value: string, previous: string | null) {
  return (await api.patch<{ value: string | null; affected: number }>(`${BASE}/cell`,
    { target, id, field, value, previous: previous ?? "" })).data;
}

/** Excel o CSV ng lahat ng tumutugma (hindi lang ang pahina) */
export function exportListing(p: ListingQuery, format: "xlsx" | "csv", columns: string[], all = false) {
  return downloadFile(`${BASE}/export.${format}`,
    { ...params(p), columns: ["num", ...columns].join(","), scope: all ? "all" : undefined },
    `company-department-list.${format}`);
}

/** Batch 14: palitan ang skills ng isang company; `previous` = ang nakita ng user (409 STALE kapag iba na) */
export async function putCompanySkills(companyId: number, skills: string[], previous: string[]) {
  return (await api.put<{ skills: string[]; affected: number }>(`${BASE}/skills`, { companyId, skills, previous })).data;
}

/** Batch 14: babala (araw) bago matapos ang MOA, kada coordinator */
export async function saveMoaWarningDays(days: number) {
  return (await api.patch<{ days: number }>("/coordinator/settings/moa-warning-days", { days })).data;
}

// ---------- Batch 36: bulk sa mga company ----------

const BULK = "/coordinator/companies/bulk";
/** Hanggang 500 company, isa-isang transaction */
const BULK_TIMEOUT = 3 * 60_000;

/** Excel o CSV ng mga napiling company lang, sa parehong filter, ayos at column ng listahan */
export function exportSelected(p: ListingQuery, format: "xlsx" | "csv", columns: string[], companyIds: number[]) {
  return downloadPost(`${BASE}/export-selected.${format}`,
    { ...params(p), companyIds, columns: ["num", ...columns].join(",") }, `company-department-list.${format}`);
}

export async function bulkNature(semesterId: number, items: NatureChange[]) {
  return (await api.post<BulkItemsResult>(`${BULK}/nature`, { semesterId, items }, { timeout: BULK_TIMEOUT })).data;
}

export async function bulkArchive(semesterId: number, ids: number[], action: "archive" | "restore") {
  return (await api.post<BulkItemsResult>(`${BULK}/${action}`, { semesterId, ids }, { timeout: BULK_TIMEOUT })).data;
}

/** Walang undo: binubura ang company, mga department at skills; ang may record ng student o MOA ay nilalaktawan */
export async function removeCompanies(semesterId: number, ids: number[]) {
  return (await api.post<BulkItemsResult>(`${BULK}/remove`, { semesterId, ids }, { timeout: BULK_TIMEOUT })).data;
}
