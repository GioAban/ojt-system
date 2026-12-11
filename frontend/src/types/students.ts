import type { AddressView } from "@/lib/address";
export interface StudentRow {
  id: number;
  studentNumber: string;
  lastname: string;
  firstname: string;
  middleInitial: string | null;
  gender: string;
  year: string | null;
  contact: string | null;
  email: string | null;
  birthday: string | null;
  address: string | null;
  /** Batch 29: null = lumang tinype na address */
  addressParts?: AddressView | null;
  subjectCode: string;
  status: string;
  archived: boolean;
  companyName: string | null;
  departmentName: string | null;
  registered: boolean;
  /** Batch 16: ang badge ng account (Archived ay ang archived na flag) */
  accountState?: AccountState;
  /** Batch 16: Subject code (hal. C223-C224); ang subjectCode sa itaas ay ang Course code. Wala sa lumang naka-cache. */
  ojtSubjectCode?: string | null;
  passwordExpiresAt?: string | null;
  setupCompletedAt?: string | null;
  disabledReason?: string | null;
  emailConfirmed?: boolean;
  /** Batch 16: lahat ng contact number, ang pangunahin (contact) muna */
  contacts?: string[];
  /** Batch 18: para sa Advanced settings ng Students list (wala sa lumang naka-cache; null kapag hindi naaangkop) */
  companyId?: number | null;
  departmentId?: number | null;
  startDate?: string | null;
  endDate?: string | null;
  deployedAt?: string | null;
  requiredHours?: number | null;
  requiredSource?: "program" | "custom" | null;
  programHours?: number | null;
  renderedHours?: number | null;
  hoursProgress?: number | null;
  /** Checked / lahat ng requirement; null sa sagot ng isang edit (pinapanatili ang dati) */
  requirementsDone?: number | null;
  requirementsTotal?: number | null;
  moaState?: "none" | "valid" | "expiring" | "expired" | null;
  moaDaysLeft?: number | null;
  /** Batch 22: pag-verify pagkatapos ng setup; null kapag hindi kailanman tinanong */
  verification?: Verification | null;
}

/**
 * Batch 14 + 16: REGISTERED, NOT_REGISTERED, IMPORTED (first login
 * pending), TEMPORARY (temporary password), EXPIRED (temporary password expired), DISABLED.
 */
export type AccountState = "REGISTERED" | "NOT_REGISTERED" | "IMPORTED" | "TEMPORARY" | "EXPIRED" | "DISABLED"
  /** Batch 22: tapos na ang setup; naghihintay ng link (email) o ng coordinator */
  | "VERIFY_EMAIL" | "AWAITING_APPROVAL";

/** Batch 22 */
export type VerificationStatus = "WAITING_EMAIL" | "WAITING_YOU" | "VERIFIED";

export interface Verification {
  status: VerificationStatus | null;
  verifiedAt: string | null;
  /** "Email", "You", o pangalan ng ibang coordinator */
  verifiedBy: string | null;
  linkSentAt: string | null;
  linkProblem: "NOT_SENT" | "NOT_ME" | null;
}

/** Batch 16: sagot ng Reset password / Give login: ang tuntunin, hindi ang password */
export interface AccountResult {
  studentId: number;
  name: string;
  state: AccountState;
  expiresAt: string | null;
  rule: string;
  /** "Student ID + J + D" */
  example: string;
}

/** Batch 16: isang pangyayari sa account */
export interface AccountEvent {
  type: string;
  at: string;
  actor: string;
  detail: string | null;
  bulk: boolean;
}

/** Batch 14: pinagmulan ng record at kalagayan ng account */
export interface RecordInfo {
  accountState: AccountState;
  /** COORDINATOR (Add student) o REGISTRATION */
  source: string | null;
  encodedBy: string | null;
  encodedAt: string | null;
  attestedAt: string | null;
  registeredAt: string | null;
  privacyAckAt: string | null;
  privacyAckVersion: string | null;
}

export interface StudentListData {
  semesterId: number;
  programName: string | null;
  programAbbreviation: string | null;
  students: StudentRow[];
}

export interface StudentDetail {
  student: StudentRow;
  parent: string | null;
  guardian: string | null;
  moaStatus: string | null;
  deployedDate: string | null;
  startTrainingDate: string | null;
  completedDate: string | null;
  renderedHours: number | null;
  trainingDuration: number | null;
  companyAddress: string | null;
  supervisorName: string | null;
  supervisorPosition: string | null;
  employabilityLevel: string | null;
  requirements: Record<string, number>;
  /** Petsa at oras ng pag-deploy ("2026-07-01T08:30", o petsa lang sa luma) */
  deployedAt?: string | null;
  endTrainingDate?: string | null;
  /** Batch 14 */
  record?: RecordInfo | null;
  /** Batch 38: version ng profile photo; null o wala = walang photo */
  photoVersion?: string | null;
}

export interface StudentForm {
  studentNumber: string;
  lastname: string;
  firstname: string;
  middleInitial: string;
  gender: string;
  year: string;
  course: string;
}

/** Batch 16: resulta ng isang id sa bulk (pareho ang hugis sa server) */
export interface BulkItem {
  id: number | null;
  name: string | null;
  ok: boolean;
  status: string | null;
  reason: string | null;
  emailSent: boolean | null;
}

export interface BulkItemsResult {
  done: number;
  skipped: number;
  problems: string[];
  results: BulkItem[];
  emailsNotSent: number;
}
