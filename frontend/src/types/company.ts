import type { AddressView } from "@/lib/address";
export interface DepartmentItem {
  id: number;
  name: string | null;
  slots: number;
  filled: number;
  supervisorFullname: string | null;
  supervisorPosition: string | null;
  supervisorContactNumber: string | null;
  supervisorEmail: string | null;
  status: string;
  moaStart: string | null;
  moaExpiration: string | null;
  archived: boolean;
  moaFiles: MoaFileItem[];
  /** Deployed + Completed ngayon (Batch 11; parehong kahulugan ng Analytics) */
  deployed: number;
}

export interface CompanyItem {
  id: number;
  name: string;
  address: string;
  /** Batch 29: null = lumang tinype na address */
  addressParts?: AddressView | null;
  location: string | null;
  contactNumber: string;
  natureId: number | null;
  /** Ang ipinapakita: ang paliwanag kapag "Other" at may laman, kung hindi ang pangalan */
  nature: string | null;
  /** Paliwanag ng "Other" (para sa Edit); null kapag hindi Other o wala pa */
  natureOther: string | null;
  description: string | null;
  /** Immediate supervisor ng company; null kapag wala */
  supervisorName: string | null;
  supervisorPosition: string | null;
  supervisorContactNumber: string | null;
  supervisorEmail: string | null;
  idType: string | null;
  idNumber: string | null;
  archived: boolean;
  placed: number;
  /** Deployed + Completed ngayon (Batch 11; parehong kahulugan ng Company information at Analytics) */
  deployed: number;
  slots: number;
  departments: DepartmentItem[];
  /** Skills na kailangan ng company (para sa pagtutugma sa students) */
  skills: string[];
}

export interface MoaFileItem {
  id: number;
  name: string;
  contentType: string;
  size: number;
  uploadedAt: string | null;
}

export interface NatureItem {
  id: number;
  name: string;
}

export interface CompaniesData {
  semesterId: number;
  companies: CompanyItem[];
  natures: NatureItem[];
  /** Batch 14: petsa ngayon sa Asia/Manila at ang babala (araw) ng coordinator */
  today?: string;
  moaWarningDays?: number;
}

/** Isang row ng Company & department list */
export interface ListingRow {
  key: string;
  company: CompanyItem;
  department: DepartmentItem | null;
}

// ---- Batch 11: Deployed students ng isang company -------------------------

export interface DeploymentRow {
  studentId: number;
  studentNumber: string;
  name: string;
  section: string | null;
  departmentId: number | null;
  departmentName: string | null;
  status: string;
  deployedAt: string | null;
  startDate: string | null;
  endDate: string | null;
}

export interface DeploymentDepartment {
  id: number;
  name: string;
  slots: number;
  filled: number;
}

/** Batch 17: slots ng company na walang department; exists = false kapag itatanong pa sa dialog */
export interface CompanySlots {
  exists: boolean;
  archived: boolean;
  slots: number;
  filled: number;
}

export interface CompanyDeployments {
  companyId: number;
  companyName: string;
  departments: DeploymentDepartment[];
  deployed: DeploymentRow[];
  assigned: DeploymentRow[];
  /** Batch 17: may totoong department (kailangan pumili); wala = company lang */
  hasDepartments?: boolean;
  /** Batch 17: null kapag may department ang company */
  companySlots?: CompanySlots | null;
}

export interface DeployableStudent {
  studentId: number;
  studentNumber: string;
  name: string;
  section: string | null;
  status: string;
  currentCompany: string | null;
}
