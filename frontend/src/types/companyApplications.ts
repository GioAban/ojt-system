/**
 * Batch 19: inalis na ang pag-apply ng student sa company (kasama ang mga type nito). Ang natira ay para sa
 * duplicate check ng lumang paghiling ng company (RequestCompanyDialog, hindi ginagamit).
 */
export interface MatchDepartment {
  id: number;
  name: string;
  status: string;
}

export interface MatchCompany {
  companyId: number;
  name: string;
  address: string;
  listed: boolean;
  sameDepartment: boolean;
  departments: MatchDepartment[];
}

export interface CheckResult {
  matches: MatchCompany[];
  exactDuplicate: boolean;
}
