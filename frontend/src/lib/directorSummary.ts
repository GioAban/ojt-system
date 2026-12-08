/** Batch 24: ang mga card ng Dashboard ng director (bilang lang, lahat ng semester) */
export interface DirectorSummary {
  coordinators: number;
  students: number;
  companies: number;
  departments: number;
}

export const ALL_SEMESTERS_RULE = "All semesters, including archived";

export const SUMMARY_CARDS: { key: keyof DirectorSummary; title: string; rule: string }[] = [
  { key: "coordinators", title: "Coordinators", rule: "Active accounts" },
  { key: "students", title: "Students", rule: ALL_SEMESTERS_RULE },
  { key: "companies", title: "Companies", rule: ALL_SEMESTERS_RULE },
  { key: "departments", title: "Departments", rule: ALL_SEMESTERS_RULE },
];

export function formatCount(n: number) {
  return new Intl.NumberFormat("en-US").format(n);
}
