// Annual Report (Annex C): header mula sa system at mga isyung tina-type ng coordinator.
// Batch 11: inalis ang "SUMMARY OF STUDENT INTERNS"; ang lumang naka-save na buod ay binabasa pero hindi ginagamit.

import { displayOf } from "@/lib/reportDisplay";
import { newId } from "@/lib/hteReport";
import { signatoryLive, type CellDef } from "@/lib/hteCells";
import {
  DEFAULT_DISPLAY, DEFAULT_PAGE_SETTINGS,
  type AnnualContent, type AnnualIssue, type ReportContext, type ReportSource,
  type SignatoryRole, type SignatorySet,
} from "@/types/reports";

const SIG_LABEL: Record<SignatoryRole, string> = {
  prepared: "Prepared by",
  programHead: "Noted, program head",
  dean: "Noted, dean",
  chair: "Certified true and correct",
};

export const ISSUE_COLUMNS: { key: keyof Omit<AnnualIssue, "id">; label: string; placeholder: string }[] = [
  { key: "issue", label: "ISSUES AND CONCERNS ENCOUNTERED", placeholder: "Issue or concern" },
  { key: "solution", label: "SOLUTIONS", placeholder: "How it was addressed" },
  { key: "recommendation", label: "RECOMMENDATIONS", placeholder: "Recommendation" },
];

/** Ang mga napiling column ng table ng mga isyu, sa ayos na pinili ng coordinator */
export function annualColumns(c: AnnualContent) {
  return {
    issues: c.issueColumns.map((k) => ISSUE_COLUMNS.find((col) => col.key === k)).filter((x) => x !== undefined),
  };
}

export const DEFAULT_ISSUE_COLUMNS = ISSUE_COLUMNS.map((col) => col.key as string);
/** Default ng papel ng Annual Report */
export const ANNUAL_PAGE_DEFAULTS = { ...DEFAULT_PAGE_SETTINGS, orientation: "landscape" as const };

export const blankIssue = (): AnnualIssue => ({ id: newId(), issue: "", solution: "", recommendation: "" });

/** Ang header mula sa system (para sa bagong report at sa "Regenerate from live data") */
export function defaultHeader(c: ReportContext) {
  return {
    annexLabel: "ANNEX “C”",
    titleLines: ["ANNUAL REPORT ON THE", "STUDENT INTERNSHIP PROGRAM IN THE PHILIPPINES (SIPP)"],
    semesterLine: `AY ${[c.term, c.schoolYear].filter(Boolean).join(" ")}`,
    hei: c.hei,
    address: c.address,
    degreeProgram: c.programName,
  };
}

export function buildAnnualContent(source: ReportSource): AnnualContent {
  return {
    ...defaultHeader(source.context),
    issues: [blankIssue(), blankIssue(), blankIssue()],
    issueColumns: ISSUE_COLUMNS.map((col) => col.key),
    settings: { ...DEFAULT_PAGE_SETTINGS, orientation: "landscape" },
    subtitle: "",
    headerText: "",
    footerText: "",
    display: { ...DEFAULT_DISPLAY },
  };
}

const text = (v: unknown) => (typeof v === "string" ? v : "");

/** Sinusuri ang na-load na laman; pinupunan ang kulang na bahagi */
export function parseAnnualContent(raw: unknown): AnnualContent | null {
  if (!raw || typeof raw !== "object") return null;
  const c = raw as Partial<AnnualContent>;
  // Ang lumang kopya ay may "summary" at "summaryColumns": hindi na ginagamit at nawawala sa susunod na save
  if (!Array.isArray(c.issues)) return null;
  return {
    annexLabel: text(c.annexLabel),
    titleLines: Array.isArray(c.titleLines) ? c.titleLines.map(text) : [],
    semesterLine: text(c.semesterLine),
    hei: text(c.hei),
    address: text(c.address),
    degreeProgram: text(c.degreeProgram),
    issues: c.issues.map((r) => ({
      id: r.id || newId(), issue: text(r.issue), solution: text(r.solution), recommendation: text(r.recommendation),
    })),
    issueColumns: Array.isArray(c.issueColumns) ? c.issueColumns : ISSUE_COLUMNS.map((col) => col.key),
    settings: { ...DEFAULT_PAGE_SETTINGS, ...(c.settings ?? {}) },
    pending: c.pending && typeof c.pending === "object" ? c.pending : {},
    subtitle: text(c.subtitle),
    headerText: text(c.headerText),
    footerText: text(c.footerText),
    display: displayOf(c.display),
  };
}

/** Lahat ng nae-edit na teksto, ayon sa pagbasa; para sa accessibility at bottom sheet */
export function annualCells(c: AnnualContent, people: SignatorySet): CellDef[] {
  const { issues } = annualColumns(c);
  const cells: CellDef[] = [
    { id: "h:annex", label: "Annex label", value: c.annexLabel },
    ...c.titleLines.map((l, i) => ({ id: `h:title:${i}`, label: `Title line ${i + 1}`, value: l })),
    { id: "h:sem", label: "School year line", value: c.semesterLine },
    { id: "h:hei", label: "HEI", value: c.hei },
    { id: "h:address", label: "Address", value: c.address },
    { id: "h:degree", label: "Degree program", value: c.degreeProgram },
  ];
  c.issues.forEach((r, i) => {
    for (const col of issues) {
      cells.push({ id: `i:${r.id}:${col.key}`, label: `${col.label}, row ${i + 1}`, value: r[col.key], multiline: true });
    }
  });
  for (const role of Object.keys(SIG_LABEL) as SignatoryRole[]) {
    cells.push({ id: `sig:${role}:name`, label: `${SIG_LABEL[role]}, name`, value: people[role].name });
    cells.push({ id: `sig:${role}:title`, label: `${SIG_LABEL[role]}, title`, value: people[role].title });
  }
  return cells;
}

/** Ang halaga sa system o template ng bawat cell na mayroon nito; ang mga isyu ay wala */
export function annualLiveIndex(source: ReportSource): Map<string, string> {
  const live = new Map<string, string>();
  const h = defaultHeader(source.context);
  live.set("h:annex", h.annexLabel);
  h.titleLines.forEach((l, i) => live.set(`h:title:${i}`, l));
  live.set("h:sem", h.semesterLine);
  live.set("h:hei", h.hei);
  live.set("h:address", h.address);
  live.set("h:degree", h.degreeProgram);
  signatoryLive(source.context, live);
  return live;
}

/** Isinusulat ang teksto ng isang cell (hindi kasama ang pirmahan) */
export function applyAnnualCell(c: AnnualContent, id: string, value: string): AnnualContent {
  const [kind, ref, field] = id.split(":");
  if (kind === "h") {
    switch (ref) {
      case "annex": return { ...c, annexLabel: value };
      case "sem": return { ...c, semesterLine: value };
      case "hei": return { ...c, hei: value };
      case "address": return { ...c, address: value };
      case "degree": return { ...c, degreeProgram: value };
      case "title": return { ...c, titleLines: c.titleLines.map((l, i) => (i === Number(field) ? value : l)) };
      default: return c;
    }
  }
  if (kind === "i") return { ...c, issues: c.issues.map((r) => (r.id === ref ? { ...r, [field]: value } : r)) };
  return c;
}
