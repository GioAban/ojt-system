import type { CompanyInfoSort, CompanyInfoStatus } from "@/types/companyInfo";

export type CompanyInfoColumnKey =
  | "studentId" | "name" | "code" | "company" | "address" | "contact" | "supervisor" | "position"
  | "started" | "ended" | "location" | "department" | "status" | "year" | "deployedOn";

/**
 * Ayos at lapad ng mga column. Ang Advanced settings at ang Excel ay parehong kumukuha rito.
 * Batch 12: magkahiwalay na column ang Date started at Date ended, parehong nakikita sa simula.
 */
export const COMPANY_INFO_COLUMNS: { key: CompanyInfoColumnKey; label: string; width: number; sort?: CompanyInfoSort }[] = [
  { key: "studentId", label: "Student ID", width: 124 },
  { key: "name", label: "Name", width: 190, sort: "name" },
  { key: "code", label: "Code", width: 80 },
  { key: "company", label: "Company name", width: 260, sort: "company" },
  { key: "address", label: "Company address", width: 260 },
  { key: "contact", label: "Contact No.", width: 150 },
  { key: "supervisor", label: "Supervisor's name", width: 190 },
  { key: "position", label: "Position", width: 170 },
  { key: "started", label: "Date started", width: 150, sort: "started" },
  { key: "ended", label: "Date ended", width: 150, sort: "ended" },
  { key: "location", label: "Location", width: 140 },
  { key: "department", label: "Department", width: 160 },
  { key: "status", label: "Status", width: 110 },
  { key: "year", label: "Year level", width: 100 },
  { key: "deployedOn", label: "Deployed on", width: 170 },
];

export const DEFAULT_HIDDEN: CompanyInfoColumnKey[] = ["department", "status", "year", "deployedOn"];

/**
 * Iisang susi para sa Students at Tracking: isang beses lang pipili ang coordinator. Kada coordinator ang laman
 * (useHiddenColumns ay naglalagay ng email ng may-ari sa susi).
 */
export const STORAGE_KEY = "company-information";

export const STATUS_OPTIONS: { value: CompanyInfoStatus; label: string }[] = [
  { value: "deployed_completed", label: "Deployed and completed" },
  { value: "deployed", label: "Deployed" },
  { value: "completed", label: "Completed" },
  { value: "assigned", label: "Assigned, not deployed" },
  { value: "all", label: "All with a company" },
];

export const PAGE_SIZES = [10, 20, 50] as const;
