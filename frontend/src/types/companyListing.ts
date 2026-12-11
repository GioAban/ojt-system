import type { AddressView } from "@/lib/address";
/** Batch 13: isang row ng Companies → Company & department list (isang department, o company na walang department) */
export interface ListingRow {
  key: string;
  companyId: number;
  departmentId: number | null;
  company: string;
  natureId: number | null;
  nature: string | null;
  address: string | null;
  /** Batch 29: null = lumang tinype na address */
  addressParts?: AddressView | null;
  location: string | null;
  contact: string | null;
  department: string | null;
  approval: string | null;
  supervisor: string | null;
  position: string | null;
  supervisorContact: string | null;
  supervisorEmail: string | null;
  /** Saan galing ang ipinapakitang supervisor */
  supervisorFrom: "department" | "company" | null;
  /** Saan isusulat ang pagbabago ng supervisor */
  supervisorEditTarget: "department" | "company";
  supervisorMissing: boolean;
  moaStart: string | null;
  moaExpiration: string | null;
  moaFiles: number;
  slots: number | null;
  filled: number | null;
  deployed: number | null;
  skills: string[];
  companyArchived: boolean;
  departmentArchived: boolean;
  /** Ilang student ang tatamaan ng pagbabago ng company / ng department */
  companyStudents: number;
  departmentStudents: number;
  companyDeployed: number;
  possibleDuplicateOf: { id: number; name: string }[];
  /** Batch 14: araw bago matapos ang MOA (Asia/Manila; negatibo = lumipas na) at ang kalagayan */
  moaDaysLeft?: number | null;
  moaState?: "none" | "valid" | "expiring" | "expired";
}

export interface ListingGroup {
  key: string;
  label: string;
  rows: number;
  students: number;
  startsBefore: boolean;
}

/** Batch 36: isang company na tumutugma sa filter, sa lahat ng pahina (para sa bulk) */
export interface CompanyMatch {
  id: number;
  name: string;
  natureId: number | null;
  natureOther: string | null;
  archived: boolean;
}

/** GET /coordinator/companies/listing */
export interface ListingPage {
  rows: ListingRow[];
  total: number;
  /** 1-based */
  page: number;
  size: number;
  groups: ListingGroup[];
  natures: { id: number; name: string }[];
  duplicates: number;
  /** Batch 14 */
  today?: string;
  moaWarningDays?: number;
  /** Mga aktibong department na malapit nang matapos / tapos na ang MOA (para sa mabilis na chip) */
  moaExpiring?: number;
  moaExpired?: number;
  /** Batch 36: wala sa lumang naka-cache na sagot */
  matches?: CompanyMatch[];
}

export type ListingMoa = "all" | "expiring" | "expired";

export type ListingStatus = "active" | "archived" | "all";
export type ListingApproval = "all" | "approved" | "pending";
export type ListingSlots = "all" | "open" | "full" | "none";
