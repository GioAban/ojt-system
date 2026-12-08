import type { AddressView } from "@/lib/address";
/** Isang student sa kasalukuyan niyang company (Companies → Company information) */
export interface CompanyInfoRow {
  id: number;
  studentNumber: string;
  firstname: string;
  lastname: string;
  middleInitial: string | null;
  subjectCode: string;
  year: string | null;
  status: string;
  companyId: number;
  companyName: string;
  departmentId: number;
  departmentName: string | null;
  address: string | null;
  /** Batch 29: null = lumang tinype na address */
  addressParts?: AddressView | null;
  contactNumber: string | null;
  location: string | null;
  supervisorName: string | null;
  supervisorPosition: string | null;
  /** Saan isusulat ang pagbabago ng supervisor: sariling supervisor ng department, o immediate supervisor ng company */
  supervisorEditTarget: "department" | "company";
  startDate: string | null;
  endDate: string | null;
  deployedAt: string | null;
  /** Batch 13: required hours ng student; saan galing; ang sa program; at ang Checked na oras (gaya ng Dashboard) */
  requiredHours: number | null;
  requiredSource: "program" | "custom" | null;
  programHours: number | null;
  renderedHours: number;
  /** Batch 16: Student.accountDisplay */
  accountState?: string | null;
  /** Batch 16: Subject code */
  ojtSubjectCode?: string | null;
}

export type CompanyInfoStatus = "deployed_completed" | "deployed" | "completed" | "assigned" | "all";
/** Batch 13: anumang column na nasa whitelist ng server (CompanyInfoListService.SORT_FIELDS) */
export type CompanyInfoSort = string;

export interface CompanyInfoGroup {
  key: string;
  label: string;
  rows: number;
  startsBefore: boolean;
}

/** GET /coordinator/tracking/company-info/page */
export interface CompanyInfoPage {
  rows: CompanyInfoRow[];
  total: number;
  /** 0-based */
  page: number;
  size: number;
  filters: {
    companies: { id: number; name: string }[];
    departments: { id: number; companyId: number; name: string }[];
    sections: string[];
    /** Batch 16: mga Subject code */
    subjectCodes?: string[];
  };
  /** Batch 13: mga pangkat sa pahinang ito (kapag may Group) */
  groups: CompanyInfoGroup[];
  /** Batch 15: mga student na wala pang company (hindi lumalabas dito) */
  unplacedCount?: number;
  /** Batch 15: may company pero itinago ng Status filter */
  hiddenByStatus?: number;
}

export interface CompanyInfoEditResult {
  value: string | null;
  affected: number;
}
