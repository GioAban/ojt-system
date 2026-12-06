import type { CompanyInfoSort, CompanyInfoStatus } from "@/types/companyInfo";

export type CompanyInfoColumnKey =
  | "studentId" | "name" | "code" | "ojtSubjectCode" | "company" | "address" | "contact" | "supervisor" | "position"
  | "started" | "ended" | "location" | "department" | "status" | "year" | "deployedOn"
  | "requiredHours" | "requiredSource" | "hours" | "progress";

/**
 * Ayos at lapad ng mga column. Ang Advanced settings at ang Excel ay parehong kumukuha rito.
 * Batch 12: magkahiwalay na column ang Date started at Date ended, parehong nakikita sa simula.
 */
export const COMPANY_INFO_COLUMNS: {
  key: CompanyInfoColumnKey; label: string; width: number; sort?: CompanyInfoSort; group: "Student" | "Company" | "Training" | "Hours";
}[] = [
  { key: "studentId", label: "Student ID", width: 124, sort: "studentId", group: "Student" },
  { key: "name", label: "Name", width: 190, sort: "name", group: "Student" },
  { key: "code", label: "Course code", width: 100, sort: "code", group: "Student" },
  { key: "ojtSubjectCode", label: "Subject code", width: 120, sort: "ojtSubjectCode", group: "Student" },
  { key: "company", label: "Company name", width: 260, sort: "company", group: "Company" },
  { key: "address", label: "Company address", width: 260, sort: "address", group: "Company" },
  { key: "contact", label: "Contact No.", width: 150, sort: "contact", group: "Company" },
  { key: "supervisor", label: "Supervisor's name", width: 190, sort: "supervisor", group: "Company" },
  { key: "position", label: "Position", width: 170, sort: "position", group: "Company" },
  { key: "started", label: "Date started", width: 150, sort: "started", group: "Training" },
  { key: "ended", label: "Date ended", width: 150, sort: "ended", group: "Training" },
  { key: "location", label: "Location", width: 140, sort: "location", group: "Company" },
  { key: "department", label: "Department", width: 160, sort: "department", group: "Company" },
  { key: "status", label: "Status", width: 110, sort: "status", group: "Student" },
  { key: "year", label: "Year level", width: 100, sort: "year", group: "Student" },
  { key: "deployedOn", label: "Deployed on", width: 170, sort: "deployedOn", group: "Training" },
  // Batch 13: required hours (galing sa program o custom) at ang Checked na oras, gaya ng Dashboard
  { key: "requiredHours", label: "Required hours", width: 150, sort: "requiredHours", group: "Hours" },
  { key: "requiredSource", label: "Required hours from", width: 130, group: "Hours" },
  { key: "hours", label: "Hours rendered", width: 120, sort: "hours", group: "Hours" },
  { key: "progress", label: "Progress", width: 150, sort: "progress", group: "Hours" },
];

export const DEFAULT_HIDDEN: CompanyInfoColumnKey[] = [
  "department", "status", "year", "deployedOn", "requiredHours", "requiredSource", "hours", "progress",
];

export const SORT_FIELDS = [...new Set(COMPANY_INFO_COLUMNS.map((c) => c.sort).filter((s): s is string => !!s))];

export const DEFAULT_SORT = [{ field: "name", desc: false }];

export const GROUPS = ["none", "company", "department"] as const;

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
