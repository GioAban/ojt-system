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
  contactNumber: string | null;
  location: string | null;
  supervisorName: string | null;
  supervisorPosition: string | null;
  /** Saan isusulat ang pagbabago ng supervisor: sariling supervisor ng department, o immediate supervisor ng company */
  supervisorEditTarget: "department" | "company";
  startDate: string | null;
  endDate: string | null;
  deployedAt: string | null;
}

export type CompanyInfoStatus = "deployed_completed" | "deployed" | "completed" | "assigned" | "all";
export type CompanyInfoSort = "name" | "company" | "started" | "ended";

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
  };
}

export interface CompanyInfoEditResult {
  value: string | null;
  affected: number;
}
