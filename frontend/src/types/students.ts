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
}

/**
 * Batch 14 + 16: REGISTERED, PENDING (may naghihintay na registration), NOT_REGISTERED, IMPORTED (first login
 * pending), TEMPORARY (temporary password), EXPIRED (temporary password expired), DISABLED.
 */
export type AccountState = "REGISTERED" | "PENDING" | "NOT_REGISTERED" | "IMPORTED" | "TEMPORARY" | "EXPIRED" | "DISABLED";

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

/** Bilang ng registration bawat status */
export interface EnrollmentLinkState {
  exists: boolean;
  token: string | null;
  open: boolean;
  dueDate: string | null;
  active: boolean;
  pending: number;
  verified: number;
  rejected: number;
  total: number;
  /** "Also require my approval" */
  requireApproval: boolean;
  /** Hindi pa na-verify ang email */
  awaitingEmail: number;
  revoked: number;
}

/**
 * EMAIL_PENDING = hinihintay ang link sa email; PENDING = hinihintay ang approval ng coordinator;
 * VERIFIED = may account na; REJECTED; REVOKED = inalis ang account
 */
export type RegistrationStatus = "EMAIL_PENDING" | "PENDING" | "VERIFIED" | "REJECTED" | "REVOKED";

/** Isang row sa Pending registrations tab */
export interface RegistrationRow {
  id: number;
  studentNumber: string;
  lastname: string;
  firstname: string;
  middleInitial: string | null;
  year: string | null;
  gender: string;
  course: string;
  email: string;
  status: RegistrationStatus;
  rejectReason: string | null;
  createdAt: string | null;
  decidedAt: string | null;
  /** Na-verify ng student ang email (false sa mga registration bago nagkaroon ng email) */
  emailVerified: boolean;
  /** Kailan huling naipadala ang verification link */
  linkSentAt: string | null;
  /** Ang account na nagawa (para sa Revoke) */
  studentId: number | null;
  provider?: string | null;
  /** Batch 14: ang record (Not registered) na iuugnay; null = bagong student */
  linkStudentId?: number | null;
  /** strong | weak | null (hindi pa napatunayan ang email) */
  linkMatch?: "strong" | "weak" | null;
}

/** Batch 14: paghahambing bago ang "Verify and link" */
export interface LinkCompare {
  registrationId: number;
  studentId: number;
  recordAddedAt: string | null;
  registeredAt: string | null;
  match: "strong" | "weak";
  emailVerified: boolean;
  fields: { label: string; record: string | null; registration: string | null; differs: boolean }[];
}

export interface BulkResult {
  done: number;
  skipped: number;
  problems: string[];
}

/** Ang lumang sagot ng approve ng registration (dating may password); para sa Registrations lang */
export interface ApprovalResult {
  studentId: number;
  name: string;
  email: string;
  temporaryPassword: string;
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
