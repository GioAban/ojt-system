export interface DepartmentOption {
  id: number;
  name: string | null;
  slots: number;
  filled: number;
  current: boolean;
  supervisorFullname: string | null;
  supervisorPosition: string | null;
  supervisorContactNumber: string | null;
  supervisorEmail: string | null;
  status: string;
  moaStart: string | null;
  moaExpiration: string | null;
}

/** Batch 17: saan ilalagay: isang department, o ang company lang (departmentId = null) */
export interface PlacementTarget {
  companyId: number;
  departmentId: number | null;
  /** Kapag gagawin pa ang slots ng company na walang department */
  slots: number | null;
}

export interface CompanyOption {
  id: number;
  name: string;
  address: string;
  location: string | null;
  contactNumber: string;
  nature: string | null;
  description: string | null;
  supervisorName: string | null;
  supervisorPosition: string | null;
  departments: DepartmentOption[];
  /** Batch 17: may totoong department (kailangan pumili) */
  hasDepartments?: boolean;
  /** Batch 17: slots ng company na walang department; null kapag may department */
  companySlots?: import("@/types/company").CompanySlots | null;
}

export interface AssignmentResult {
  departmentId: number;
  departmentName: string | null;
  companyName: string;
}
