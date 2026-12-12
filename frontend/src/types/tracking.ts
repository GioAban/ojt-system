export type RequirementType = "initial" | "pre" | "post";

export type TrackingStatus =
  | "ASSIGNED"
  | "FOR_CHECKING"
  | "CHECKED"
  | "INVALID";

export type JobRelated = "RELATED" | "SOMEWHAT_RELATED" | "UNRELATED";

export type EmployabilityLevel = "HIGH" | "AVERAGE" | "LOW";

export interface TrackingRequirement {
  id: number;
  title: string;
  dueDate: string | null;
  /** Batch 21: "Who needs this?" (wala sa lumang server = Everyone) */
  appliesTo?: "ALL" | "FEMALE" | "MALE";
}

export interface TrackingStudent {
  id: number;
  studentNumber: string;
  firstname: string;
  lastname: string;
  middleInitial: string | null;
  subjectCode: string;
  moaStatus: string | null;
  companyName: string | null;
  departmentName: string | null;
  status: string;
  completedDate: string | null;
  hiredDate: string | null;
  jobRelated: JobRelated | null;
  employabilityLevel: EmployabilityLevel | null;
  predictedLevel: EmployabilityLevel | null;
  predictionConfidence: number | null;
  predictedAt: string | null;
  statuses: Record<string, TrackingStatus>;
  /** Batch 21: mga requirement na hindi para sa student na ito (N/A); hindi binibilang at wala sa filter */
  notRequired?: number[];
  /** Petsa at oras ng pag-deploy ("2026-07-01T08:30", o petsa lang sa luma) */
  deployedAt?: string | null;
  /** Period of training na ipinapakita (may kapalit na deployed / completed date) */
  trainingFrom?: string | null;
  trainingTo?: string | null;
  /** Ang naka-save lang, para sa pag-edit */
  startTrainingDate?: string | null;
  endTrainingDate?: string | null;
  /** Batch 16: Student.accountDisplay */
  accountState?: string | null;
  /** Batch 16: Subject code */
  ojtSubjectCode?: string | null;
  /** Sex at birth (naka-store bilang gender), para sa filter ng listahan */
  gender?: string | null;
}

export type EvaluationKey = "MIDTERM_EVALUATION" | "FINAL_EVALUATION";

export interface EvaluationStudent {
  id: number;
  studentNumber: string;
  firstname: string;
  lastname: string;
  middleInitial: string | null;
  subjectCode: string;
  /** Batch 16: Subject code */
  ojtSubjectCode?: string | null;
  /** Sex at birth (naka-store bilang gender), para sa filter ng listahan */
  gender?: string | null;
  status: TrackingStatus;
  open: boolean;
}

export interface EvaluationTrackingData {
  semesterId: number;
  key: EvaluationKey;
  /** Null lang kung hindi pa ito nagawa para sa semester */
  requirement: TrackingRequirement | null;
  students: EvaluationStudent[];
}

export interface TrackingData {
  semesterId: number;
  type: RequirementType;
  requirements: TrackingRequirement[];
  students: TrackingStudent[];
}
