import type { AddressView } from "@/lib/address";
import type { MaterialItem } from "@/types/requirements";

export interface StudentProfile {
  id: number;
  studentNumber: string;
  firstname: string;
  lastname: string;
  email: string;
  status: string;
  semester: string | null;
  coordinatorName: string | null;
  companyName: string | null;
  departmentName: string | null;
  renderedHours: number | null;
  trainingDuration: number | null;
  mustChangePassword: boolean;
  /** Nakilala na ang kasalukuyang bersyon ng Privacy Notice */
  privacyAcknowledged: boolean;
  /** Nag-register sa link at hindi pa kinukumpleto ang profile */
  profileRequired: boolean;
  details: StudentProfileDetails;
  /** Bagong email na naghihintay ng kumpirmasyon (Batch 11); hindi pa ito ang email ng account */
  pendingEmail?: string | null;
  /** May sariling password ang account (ang Google-only ay magse-set muna ng password) */
  emailChangeAllowed?: boolean;
  /** Batch 16: napatunayan na ang email (kailangan ng Forgot password) */
  emailConfirmed?: boolean;
  /** Batch 25: para sa name plate (program at college ng coordinator); wala sa lumang naka-cache */
  plate?: { programName: string | null; collegeName: string | null } | null;
  /** Batch 38: version ng profile photo; null o wala = walang photo (wala sa lumang naka-cache) */
  photoVersion?: string | null;
}

export interface StudentProfileDetails {
  middleInitial: string | null;
  gender: string | null;
  year: string | null;
  course: string | null;
  contact: string | null;
  birthday: string | null;
  address: string | null;
  /** Batch 29: null = lumang tinype na address */
  addressParts?: AddressView | null;
  parent: string | null;
  guardian: string | null;
  /** Batch 16: Subject code (itinatakda ng coordinator; read-only dito) */
  ojtSubjectCode?: string | null;
  /** Batch 16: lahat ng contact number, ang pangunahin muna */
  contacts?: string[];
}

// Batch 19: inalis ang StudentCompany* (listahan ng company para mag-apply)

export type WorkScope = "requirement" | "weekly" | "dtr";

/** Isang card sa Home: requirement, weekly report o DTR */
export interface WorkCard {
  scope: WorkScope;
  id: number;
  title: string;
  subtitle: string | null;
  type: string;
  instructions: string | null;
  dueDate: string | null;
  status: string;
  hasWork: boolean;
  /** Evaluation na isinara ng coordinator */
  closed: boolean;
  /** Sarado at walang ginawa ang student: "Not open yet" */
  locked: boolean;
  /** May laman lang sa Midterm at Final Evaluation; may sariling tab ang mga ito */
  systemKey: string | null;
}

export interface StudentHomeData {
  studentStatus: string;
  items: WorkCard[];
  /** Semester ng student (Batch 11: ipinapakita sa Home) */
  semester?: string | null;
  /** Pangalan ng coordinator (Batch 15: katabi ng semester sa Home); null kapag wala */
  coordinatorName?: string | null;
  /** Batch 16: ang kulang sa profile (address, birthday, family, skills); wala sa lumang naka-cache */
  profileMissing?: string[];
}

export interface SubmissionItem {
  id: number;
  kind: "FILE" | "LINK";
  name: string;
  url: string | null;
  sizeBytes: number | null;
}

export interface WorkDetail {
  scope: WorkScope;
  id: number;
  title: string;
  subtitle: string | null;
  type: string;
  instructions: string | null;
  dueDate: string | null;
  status: string;
  templateName: string | null;
  templateUrl: string | null;
  canEdit: boolean;
  canTurnIn: boolean;
  canUnsubmit: boolean;
  needsHours: boolean;
  hours: number | null;
  items: SubmissionItem[];
  closed: boolean;
  locked: boolean;
  canComment: boolean;
  /** Mga attachment ng coordinator */
  materials: MaterialItem[];
  systemKey: string | null;
  /** Batch 30: kung bakit hindi mababawi (naka-off sa setting ng coordinator); wala kapag puwede o hindi naipasa */
  unsubmitBlocked?: string | null;
  /** Batch 30: Turned in / Unsubmitted / Resubmitted */
  history?: HistoryLine[];
}

/** Batch 30: isang linya ng kasaysayan ng gawain */
export interface HistoryLine {
  action: "TURNED_IN" | "UNSUBMITTED" | "RESUBMITTED";
  label: string;
  at: string | null;
  wasChecked: boolean;
}

export interface CommentItem {
  id: number;
  author: "STUDENT" | "COORDINATOR";
  authorName: string | null;
  body: string;
  createdAt: string;
  mine: boolean;
}

export interface NotificationItem {
  key: string;
  type: string;
  title: string;
  message: string | null;
  createdAt: string;
  unread: boolean;
  link: string | null;
}

export interface NotificationsData {
  unread: number;
  items: NotificationItem[];
}
