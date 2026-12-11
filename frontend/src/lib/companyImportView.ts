import { fixCase } from "@/lib/companyImportCase";
import type { ReviewRow, Status } from "@/lib/companyImport";

/** Batch 35: mga label at kalkulasyon ng review ng company import na ginagamit ng mga component */

export const STATUS_LABEL: Record<Status, string> = {
  READY: "Ready",
  ATTENTION: "Needs attention",
  DUPLICATE: "Duplicate",
  EXCLUDED: "Excluded",
};

export type CaseField = "name" | "address" | "supervisorName" | "supervisorPosition";
export const CASE_FIELDS: { key: CaseField; label: string }[] = [
  { key: "name", label: "Company name" }, { key: "address", label: "Address" },
  { key: "supervisorName", label: "Supervisor" }, { key: "supervisorPosition", label: "Position" },
];

export type BulkAction =
  | { kind: "setNature"; natureId: number; natureOther: string }
  | { kind: "clearNature" }
  | { kind: "confirmSuggestions" }
  | { kind: "include" }
  | { kind: "exclude" }
  | { kind: "remove" }
  | { kind: "setSlots"; slots: string }
  | { kind: "fixCase"; fields: CaseField[] };

/** Ilan ang mababago ng Fix capitalisation, at ang unang lima (bago → pagkatapos) */
export function casePreview(rows: ReviewRow[], fields: CaseField[]) {
  const changes: { line: number; before: string; after: string }[] = [];
  for (const r of rows) for (const f of fields) {
    const after = fixCase(r[f]);
    if (after !== r[f]) changes.push({ line: r.line, before: r[f], after });
  }
  return changes;
}

