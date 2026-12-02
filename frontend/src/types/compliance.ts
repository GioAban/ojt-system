import type { TrackingStatus } from "@/types/tracking";

/** GET /coordinator/students/{id}/compliance */
export interface ComplianceCategory {
  key: "initial" | "pre" | "post" | "dtr" | "weekly";
  label: string;
  percent: number;
  done: number;
  total: number;
  unit: "checked" | "hours" | "months" | "rated";
  counts: { assigned: number; forChecking: number; checked: number; invalid: number };
}

export type EvaluationState = TrackingStatus | "CLOSED" | null;

export interface StudentComplianceData {
  studentId: number;
  status: string;
  trackingTab: "initial" | "pre" | "post";
  overall: number;
  hours: { rendered: number; required: number | null };
  categories: ComplianceCategory[];
  evaluations: { midterm: EvaluationState; final: EvaluationState };
}
