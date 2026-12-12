// Batch 15: sino ang nasa naka-save na report kumpara sa mga student sa system ngayon.
// Ang naka-save na report ay kopya noong ginawa; ang student na idinagdag pagkatapos ay wala rito hanggang
// piliin ng coordinator ang "Add them". Hindi kailanman awtomatiko (baka naipasa na ang report).
import { hteStudentIds, missingStudents, visibleHte } from "@/lib/hteReport";
import { buildListRows, visibleUnits } from "@/lib/listTemplates";
import { liveStudents } from "@/lib/reportStudentFilters";
import type { HteContent, ListContent, ListRow, ReportSource, ReportStudent } from "@/types/reports";

/** Pangalan sa screen (hindi ang anyo sa papel): "Abad, Ana M." */
const screenName = (s: ReportStudent) =>
  [s.lastname.trim(), [s.firstname.trim(), s.middleInitial.trim() ? `${s.middleInitial.trim().replace(/\.$/, "")}.` : ""].filter(Boolean).join(" ")]
    .filter(Boolean).join(", ");

export interface CoveragePerson {
  id: number;
  name: string;
}

export interface Coverage {
  /** Mga student sa system na wala sa report */
  added: CoveragePerson[];
  /** Mga student sa report na wala na sa system (naka-archive, inilipat o tinanggal) */
  gone: CoveragePerson[];
  /** Sadyang inalis sa report (Annex D lang) */
  leftOut: CoveragePerson[];
  /** Mga student sa report na itinatago ng filter sa gilid */
  hidden: number;
  /** Lahat ng student mo sa semester na ito (hindi kasama ang naka-archive) */
  total: number;
  archived: number;
  /** Listahan lang: mga row na nagbago ang datos sa system mula nang buuin */
  changedRows: number;
  /** Listahan lang: bagong row ng mga student na nasa report na (hal. bagong requirement) */
  extraRows: number;
}

const byName = (a: CoveragePerson, b: CoveragePerson) => a.name.localeCompare(b.name);

function people(source: ReportSource, ids: Iterable<number>): CoveragePerson[] {
  const live = new Map(source.data.students.map((s) => [s.id, s]));
  const out: CoveragePerson[] = [];
  for (const id of ids) {
    const s = live.get(id);
    if (s) out.push({ id, name: screenName(s) });
  }
  return out.sort(byName);
}

/** Annex D (HTE report at HTE list) */
export function hteCoverage(content: HteContent, source: ReportSource): Coverage {
  const inReport = hteStudentIds(content);
  const live = new Set(source.data.students.map((s) => s.id));
  const gone: CoveragePerson[] = [];
  const seen = new Set<number>();
  for (const g of content.groups) {
    for (const s of g.students) {
      if (s.studentId === null || live.has(s.studentId) || seen.has(s.studentId)) continue;
      seen.add(s.studentId);
      gone.push({ id: s.studentId, name: s.name });
    }
  }
  const shown = hteStudentIds(visibleHte(content, source));
  let hidden = 0;
  for (const id of inReport) if (live.has(id) && !shown.has(id)) hidden++;
  const leftOutIds = (content.leftOut ?? []).filter((id) => live.has(id) && !inReport.has(id));
  return {
    added: missingStudents(content, source).map((s) => ({ id: s.id, name: screenName(s) })).sort(byName),
    gone: gone.sort(byName),
    leftOut: people(source, leftOutIds),
    hidden,
    total: source.data.students.length,
    archived: source.data.archivedCount ?? 0,
    changedRows: 0,
    extraRows: 0,
  };
}

const rowKey = (r: ListRow) => JSON.stringify([r.group, r.groupOrder, r.refs ?? null, r.cells]);

/** Mga printable list */
export function listCoverage(content: ListContent, source: ReportSource): Coverage {
  const fresh = buildListRows(content.template, source);
  const freshById = new Map(fresh.map((r) => [r.id, r]));
  const saved = new Set(content.rows.map((r) => r.id));
  const studentsInReport = new Set<number>();
  for (const r of content.rows) if (r.refs) studentsInReport.add(r.refs.studentId);
  const live = new Set(source.data.students.map((s) => s.id));

  const addedIds = new Set<number>();
  let extraRows = 0;
  for (const r of fresh) {
    if (saved.has(r.id)) continue;
    if (r.refs && !studentsInReport.has(r.refs.studentId)) addedIds.add(r.refs.studentId);
    else extraRows++;
  }

  const gone = new Map<number, string>();
  let changedRows = 0;
  for (const r of content.rows) {
    if (r.refs && !live.has(r.refs.studentId)) {
      if (!gone.has(r.refs.studentId)) gone.set(r.refs.studentId, r.cells.name ?? "");
      continue;
    }
    const f = freshById.get(r.id);
    if (f && rowKey(f) !== rowKey(r)) changedRows++;
  }

  const shown = new Set<number>();
  // Kasama ang filter ng Subject code at Sex at birth (ayon sa kasalukuyang record ng student)
  for (const u of visibleUnits(content, liveStudents(source))) if (u.kind === "row" && u.row.refs) shown.add(u.row.refs.studentId);
  let hidden = 0;
  for (const id of studentsInReport) if (live.has(id) && !shown.has(id)) hidden++;

  return {
    added: people(source, addedIds),
    gone: [...gone].map(([id, name]) => ({ id, name })).sort(byName),
    leftOut: [],
    hidden,
    total: source.data.students.length,
    archived: source.data.archivedCount ?? 0,
    changedRows,
    extraRows,
  };
}

/**
 * Idinadagdag ang mga row na wala pa (bagong student o bagong requirement) nang hindi ginagalaw ang mga edit.
 * Ang mga row ng student na wala na sa system ay naiiwan.
 */
export function addMissingRows(content: ListContent, source: ReportSource): ListContent {
  const saved = new Set(content.rows.map((r) => r.id));
  const extra = buildListRows(content.template, source).filter((r) => !saved.has(r.id));
  if (extra.length === 0) return content;
  return { ...content, rows: [...content.rows, ...extra] };
}

/** Kinukuha ang bagong datos ng mga row na nasa report na; nananatili ang mga edit sa report (overrides) */
export function updateChangedRows(content: ListContent, source: ReportSource): ListContent {
  const fresh = new Map(buildListRows(content.template, source).map((r) => [r.id, r]));
  let changed = false;
  const rows = content.rows.map((r) => {
    const f = fresh.get(r.id);
    if (!f || rowKey(f) === rowKey(r)) return r;
    changed = true;
    return f;
  });
  return changed ? { ...content, rows } : content;
}

/** "Repro, Record; Repro, Login" na may "and N more" para hindi humaba sa telepono */
export function namesOf(list: CoveragePerson[], max = 5): string {
  const names = list.slice(0, max).map((p) => p.name || "Unnamed");
  const more = list.length - names.length;
  return more > 0 ? `${names.join("; ")} and ${more} more` : names.join("; ");
}
