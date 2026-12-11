/**
 * Batch 18: mga column ng Students list (Advanced settings). Iisang pinagkukunan ng table, card sa phone, search at
 * export. Ang `key` ay kapareho ng susi ng export sa server (StudentListExportService). Ang default ay ang ipinapakita
 * ng listahan bago ang Batch 18, kaya walang nawawala sa kasalukuyang mga user.
 */
export type StudentColumnKey =
  | "num" | "studentNumber" | "lastname" | "firstname" | "middleInitial" | "gender" | "course" | "ojtSubjectCode"
  | "year" | "email" | "contacts" | "birthday" | "address" | "company" | "department" | "status" | "account" | "moa"
  | "setupCompletedAt" | "passwordExpiresAt" | "startDate" | "endDate" | "deployedAt" | "requiredHours"
  | "renderedHours" | "hoursProgress" | "requirements" | "archived"
  /* Batch 22: pag-verify pagkatapos ng setup (kapareho ng mga key ng export sa server) */
  | "verificationStatus" | "verifiedAt" | "verifiedBy" | "verifyLinkSentAt";

export type StudentColumnGroup = "Student" | "Contact" | "Placement" | "Account" | "Training" | "Hours" | "Progress";

export interface StudentColumn {
  key: StudentColumnKey;
  label: string;
  width: number;
  group: StudentColumnGroup;
  /** Puwedeng iayos (pindot sa header, o Sort by sa Advanced settings) */
  sortable: boolean;
  /** Kasama sa search kapag nakikita (ang mga laging hinahanap ay nasa BASE_SEARCH ng lib/studentsList) */
  searchable: boolean;
  /** Uri ng halaga para sa ayos: text, petsa (ISO) o numero */
  kind: "text" | "date" | "number";
}

export const STUDENT_COLUMNS: StudentColumn[] = [
  { key: "num", label: "#", width: 48, group: "Student", sortable: false, searchable: false, kind: "number" },
  { key: "studentNumber", label: "Student ID", width: 130, group: "Student", sortable: true, searchable: true, kind: "text" },
  { key: "lastname", label: "Last name", width: 160, group: "Student", sortable: true, searchable: true, kind: "text" },
  { key: "firstname", label: "First name", width: 160, group: "Student", sortable: true, searchable: true, kind: "text" },
  { key: "middleInitial", label: "M.I.", width: 70, group: "Student", sortable: false, searchable: false, kind: "text" },
  { key: "gender", label: "Sex at birth", width: 110, group: "Student", sortable: true, searchable: true, kind: "text" },
  { key: "course", label: "Course", width: 110, group: "Student", sortable: true, searchable: true, kind: "text" },
  { key: "ojtSubjectCode", label: "Subject code", width: 130, group: "Student", sortable: true, searchable: true, kind: "text" },
  { key: "year", label: "Year", width: 120, group: "Student", sortable: true, searchable: true, kind: "text" },
  { key: "email", label: "Email", width: 230, group: "Contact", sortable: true, searchable: true, kind: "text" },
  { key: "contacts", label: "Contact numbers", width: 190, group: "Contact", sortable: false, searchable: true, kind: "text" },
  { key: "birthday", label: "Birthday", width: 150, group: "Contact", sortable: true, searchable: false, kind: "date" },
  { key: "address", label: "Address", width: 220, group: "Contact", sortable: true, searchable: true, kind: "text" },
  { key: "company", label: "Company", width: 200, group: "Placement", sortable: true, searchable: true, kind: "text" },
  { key: "department", label: "Department", width: 160, group: "Placement", sortable: true, searchable: true, kind: "text" },
  { key: "status", label: "Status", width: 120, group: "Placement", sortable: true, searchable: true, kind: "text" },
  { key: "moa", label: "MOA of the company", width: 160, group: "Placement", sortable: true, searchable: true, kind: "text" },
  { key: "account", label: "Account state", width: 170, group: "Account", sortable: true, searchable: true, kind: "text" },
  { key: "setupCompletedAt", label: "Account set up on", width: 150, group: "Account", sortable: true, searchable: false, kind: "date" },
  { key: "passwordExpiresAt", label: "Temporary password expires", width: 170, group: "Account", sortable: true, searchable: false, kind: "date" },
  { key: "verificationStatus", label: "Verification status", width: 170, group: "Account", sortable: true, searchable: true, kind: "text" },
  { key: "verifiedAt", label: "Verified on", width: 150, group: "Account", sortable: true, searchable: false, kind: "date" },
  { key: "verifiedBy", label: "Verified by", width: 150, group: "Account", sortable: true, searchable: true, kind: "text" },
  { key: "verifyLinkSentAt", label: "Link sent on", width: 170, group: "Account", sortable: true, searchable: false, kind: "date" },
  { key: "archived", label: "Archived", width: 100, group: "Account", sortable: false, searchable: false, kind: "text" },
  { key: "startDate", label: "Training start", width: 150, group: "Training", sortable: true, searchable: false, kind: "date" },
  { key: "endDate", label: "Training end", width: 150, group: "Training", sortable: true, searchable: false, kind: "date" },
  { key: "deployedAt", label: "Deployed on", width: 150, group: "Training", sortable: true, searchable: false, kind: "date" },
  { key: "requiredHours", label: "Required hours", width: 150, group: "Hours", sortable: true, searchable: false, kind: "number" },
  { key: "renderedHours", label: "Hours rendered", width: 120, group: "Hours", sortable: true, searchable: false, kind: "number" },
  { key: "hoursProgress", label: "Hours progress", width: 120, group: "Hours", sortable: true, searchable: false, kind: "number" },
  { key: "requirements", label: "Requirements", width: 130, group: "Progress", sortable: true, searchable: false, kind: "number" },
];

/** Nakatago sa simula: ang mga wala sa listahan bago ang Batch 18 (Email at Contact ay nakatago na noon pa) */
export const STUDENT_DEFAULT_HIDDEN: StudentColumnKey[] = [
  "email", "contacts", "birthday", "address", "moa", "setupCompletedAt", "passwordExpiresAt", "archived",
  "verificationStatus", "verifiedAt", "verifiedBy", "verifyLinkSentAt",
  "startDate", "endDate", "deployedAt", "requiredHours", "renderedHours", "hoursProgress", "requirements",
];

/** Hindi maitatago: Student ID at Name (ang checkbox, Actions at bulk bar ay wala sa listahan, laging nandiyan) */
export const STUDENT_LOCKED: StudentColumnKey[] = ["studentNumber", "lastname", "firstname"];

/** Iisang susi kada coordinator (useHiddenColumns at useTableView) */
export const STUDENT_STORAGE_KEY = "students-list";

export const STUDENT_SORT_FIELDS = STUDENT_COLUMNS.filter((c) => c.sortable).map((c) => c.key);

/** Ang dating ayos ng listahan (galing sa server: apelyido, saka pangalan) */
export const STUDENT_DEFAULT_SORT = [{ field: "lastname", desc: false }, { field: "firstname", desc: false }];

export const STUDENT_GROUPS = ["none"] as const;

export function studentColumn(key: string): StudentColumn | undefined {
  return STUDENT_COLUMNS.find((c) => c.key === key);
}

/** Para sa Advanced settings (mga pangkat at ang hindi maitatago) */
export function studentSettingsColumns() {
  return STUDENT_COLUMNS.map((c) => ({
    key: c.key, label: c.key === "num" ? "No." : c.label, group: c.group, locked: STUDENT_LOCKED.includes(c.key),
  }));
}
