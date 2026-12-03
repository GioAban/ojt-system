/**
 * Batch 13: mga column ng Company & department list: isang field bawat column. Ang Advanced settings, ang
 * table, ang card sa phone at ang export ay iisa ang pinagkukunan. Ang `sort` ay ang pangalan sa whitelist ng server.
 */
export type ListingColumnKey =
  | "company" | "nature" | "address" | "location" | "contact" | "department" | "approval" | "supervisor" | "position"
  | "supervisorContact" | "supervisorEmail" | "moaStart" | "moaExpiration" | "moaFiles" | "slots" | "filled" | "deployed"
  | "skills" | "companyStatus" | "departmentStatus" | "moaState";

export interface ListingColumn {
  key: ListingColumnKey;
  label: string;
  width: number;
  group: "Company" | "Department" | "Supervisor" | "MOA" | "Counts" | "Status";
  sort?: string;
}

export const LISTING_COLUMNS: ListingColumn[] = [
  { key: "company", label: "Company name", width: 220, group: "Company", sort: "company" },
  { key: "nature", label: "Nature of business", width: 140, group: "Company", sort: "nature" },
  { key: "address", label: "Address", width: 220, group: "Company", sort: "address" },
  { key: "location", label: "Location", width: 130, group: "Company", sort: "location" },
  { key: "contact", label: "Contact no.", width: 150, group: "Company", sort: "contact" },
  { key: "department", label: "Department", width: 150, group: "Department", sort: "department" },
  { key: "approval", label: "Approval", width: 110, group: "Department", sort: "approval" },
  { key: "supervisor", label: "Supervisor", width: 170, group: "Supervisor", sort: "supervisor" },
  { key: "position", label: "Position", width: 150, group: "Supervisor", sort: "position" },
  { key: "supervisorContact", label: "Supervisor contact", width: 150, group: "Supervisor", sort: "supervisorContact" },
  { key: "supervisorEmail", label: "Supervisor email", width: 190, group: "Supervisor", sort: "supervisorEmail" },
  { key: "moaStart", label: "MOA start", width: 140, group: "MOA", sort: "moaStart" },
  { key: "moaExpiration", label: "MOA expiration", width: 160, group: "MOA", sort: "moaExpiration" },
  { key: "moaState", label: "MOA state", width: 150, group: "MOA" },
  { key: "moaFiles", label: "Signed MOA", width: 110, group: "MOA", sort: "moaFiles" },
  { key: "slots", label: "Slots", width: 84, group: "Counts", sort: "slots" },
  { key: "filled", label: "Filled", width: 80, group: "Counts", sort: "filled" },
  { key: "deployed", label: "Deployed", width: 92, group: "Counts", sort: "deployed" },
  { key: "skills", label: "Skills", width: 200, group: "Company" },
  { key: "companyStatus", label: "Company status", width: 120, group: "Status", sort: "status" },
  { key: "departmentStatus", label: "Department status", width: 130, group: "Status", sort: "status" },
];

export const LISTING_DEFAULT_HIDDEN: ListingColumnKey[] = [
  "location", "approval", "supervisorContact", "supervisorEmail", "skills", "companyStatus", "departmentStatus",
  "moaState",
];

/** Hindi maitatago */
export const LISTING_LOCKED: ListingColumnKey[] = ["company"];

/** Iisang susi kada coordinator (useHiddenColumns at useTableView) */
export const LISTING_STORAGE_KEY = "company-department-list";

export const LISTING_SORT_FIELDS = [...new Set(LISTING_COLUMNS.map((c) => c.sort).filter((s): s is string => !!s))];

export const LISTING_DEFAULT_SORT = [{ field: "company", desc: false }, { field: "department", desc: false }];

export const LISTING_GROUPS = ["none", "company"] as const;

export const LISTING_PAGE_SIZES = [10, 20, 50, 100] as const;
