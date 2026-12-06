/** Mga sagot ng /api/coordinator/analytics/* (kapareho ng AnalyticsDtos sa backend) */

export interface Slice {
  key: string;
  label: string;
  value: number;
}

export interface Stack {
  label: string;
  values: Record<string, number>;
}

export interface AnalyticsFilters {
  sections: string[];
  /** Batch 16: mga Subject code */
  subjectCodes?: string[];
  companies: { id: number; name: string }[];
}

/** all = lahat ng semester; year = isang school year; semester = isang semester */
export type ScopeKind = "all" | "year" | "semester";

export interface Scopes {
  /** key = "2025-2026" o "unspecified"; pinakabago ang una, ang walang taon ay sa dulo */
  schoolYears: { key: string; label: string; semesterIds: number[] }[];
  semesters: { id: number; name: string; schoolYear: string }[];
}

export interface Kpis {
  students: number;
  previousStudents: number | null;
  sections: number;
  placed: number;
  hoursAvgPct: number | null;
  hoursBase: number;
  noRequiredHours: number;
  reqChecked: number;
  reqExpected: number;
  completed: number;
  uniqueStudents: number;
  semesters: number;
  /** Approved, Deployed o Completed: ang hinahatian ng placement rate */
  approvedOrHigher: number;
}

export interface Overview {
  scope: { kind: ScopeKind; label: string; semesters: number };
  kpis: Kpis;
  byStatus: Slice[];
  bySection: Slice[];
  bySex: Slice[];
  byYear: Slice[];
  statusBySection: Stack[];
}

export interface TimelinessTotals {
  onTime: number;
  late: number;
  missing: number;
  notYetDue: number;
}

/** On time vs late: parehong kahulugan ng Dashboard */
export interface RequirementsData {
  timeliness: Stack[];
  requirements: TimelinessTotals;
  dtr: TimelinessTotals;
}

export interface HoursData {
  progressBuckets: Slice[];
  bySection: { section: string; rendered: number; required: number }[];
  ratings: Slice[];
}

export interface EvaluationsData {
  scoreBuckets: { bucket: string; midterm: number; fin: number }[];
  criteriaMidterm: { name: string; pct: number; count: number }[];
  criteriaFinal: { name: string; pct: number; count: number }[];
}

export interface CompaniesData {
  perCompany: Slice[];
  noCompany: number;
  byNature: Slice[];
  skills: Slice[];
  prediction: Slice[];
}

export interface TrendRow {
  semesterId: number;
  semester: string;
  schoolYear: string;
  students: number;
  placed: number;
  completed: number;
  placementPct: number | null;
  completionPct: number | null;
  hoursAvgPct: number | null;
  reqDonePct: number | null;
  midtermAvg: number | null;
  finalAvg: number | null;
  companies: number;
  registrations: number;
  accountsCreated: number;
  approvedOrHigher: number;
}

export interface TrendsData {
  rows: TrendRow[];
}

export interface RegistrationsData {
  byStatus: Slice[];
  perWeek: { week: string; count: number }[];
  funnel: { registered: number; emailVerified: number; accountCreated: number; manual: number };
}

/** Dashboard: gawain ngayong semester */
export interface ActivityData {
  perRequirement: Stack[];
  heatmap: { rows: string[]; weeks: string[]; cells: number[][] };
  perMonth: { month: string; hours: number }[];
  dtrStatus: Stack[];
  weekly: Stack[];
  weeklyOverall: Slice[];
  evaluationStatus: Stack[];
  requests: Slice[];
  accepting: boolean;
  applications: Slice[];
  registrations: RegistrationsData;
  manualVerification: boolean;
}
