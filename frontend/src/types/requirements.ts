import type { TrackingStatus } from "@/types/tracking";
import type { WeeklyRating } from "@/types/trackingSections";

export type RequirementKind = "document" | "weekly" | "dtr";

export interface RequirementStats {
  total: number;
  checked: number;
  forChecking: number;
  invalid: number;
}

export interface DocumentItem {
  id: number;
  title: string;
  instructions: string | null;
  dueDate: string | null;
  createdAt: string | null;
  archived: boolean;
  stats: RequirementStats;
  /** May laman lang sa built-in (Midterm at Final Evaluation) */
  systemKey: string | null;
  /** Built-in lang: ilan ang bukas sa kabuuang aktibong student */
  openCount: number | null;
  studentCount: number | null;
  /** Batch 21: "Who needs this?" (wala sa lumang server = Everyone) */
  appliesTo?: "ALL" | "FEMALE" | "MALE";
  /** Batch 21: ilan ang kailangan nito, sa ilang aktibong student, at ilan ang walang kasarian */
  applicableCount?: number;
  classSize?: number;
  noGenderCount?: number;
}

export interface WeeklyItem {
  id: number;
  dateFrom: string;
  dateTo: string;
  dueDate: string | null;
  createdAt: string | null;
  archived: boolean;
  stats: RequirementStats;
}

export interface DtrItem {
  id: number;
  month: string;
  dueDate: string | null;
  createdAt: string | null;
  archived: boolean;
  stats: RequirementStats;
}

/** Attachment na inilagay ng coordinator sa requirement */
export interface MaterialItem {
  id: number;
  kind: "FILE" | "LINK";
  name: string;
  url: string | null;
  size: number | null;
  contentType: string | null;
  /** Batch 31: para sa mga file ng period (weekly report / DTR) lang */
  title?: string | null;
  category?: string | null;
}

/** Link na hindi pa nase-save */
export interface PendingLink {
  url: string;
  name: string;
}

export interface SubmissionFile {
  id: number;
  kind: "FILE" | "LINK";
  name: string;
  url: string | null;
}

export interface SubmissionStudent {
  studentId: number;
  studentNumber: string;
  firstname: string;
  lastname: string;
  middleInitial: string | null;
  status: TrackingStatus;
  files: SubmissionFile[];
  /** Batch 21: false = hindi para sa student (N/A); wala = kailangan */
  required?: boolean;
  /** Weekly report lang */
  rating?: WeeklyRating | null;
  /** DTR lang */
  hours?: number | null;
  /** Weekly report lang: comment ng supervisor */
  comment?: string | null;
  /** Ang photo version ng student (null kapag walang photo), para sa avatar sa itaas */
  photoVersion?: string | null;
  /** Subject code (ojt_subject_code), para sa filter ng listahan */
  ojtSubjectCode?: string | null;
  /** Sex at birth (naka-store bilang gender), para sa filter ng listahan */
  gender?: string | null;
}

export interface SubmissionsData {
  kind?: RequirementKind;
  requirementId: number;
  title: string;
  instructions?: string | null;
  dueDate: string | null;
  archived: boolean;
  type?: string | null;
  dateFrom?: string | null;
  dateTo?: string | null;
  materials?: MaterialItem[];
  students: SubmissionStudent[];
  systemKey?: string | null;
  /** Batch 21: "Who needs this?" */
  appliesTo?: "ALL" | "FEMALE" | "MALE";
}

export interface CommentItem {
  id: number;
  senderType: "COORDINATOR" | "COORDINATOR_STAFF" | "STUDENT";
  senderName: string;
  message: string;
  createdAt: string | null;
  mine: boolean;
}
