import api from "@/lib/api";
import { downloadFile } from "@/lib/download";
import type { ListingApproval, ListingPage, ListingSlots, ListingStatus } from "@/types/companyListing";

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
