import { suggestNatureId } from "@/lib/companyImportNature";
import { toCsv } from "@/lib/safeCsv";
import type { CompanyMatch } from "@/types/companyListing";
import type { BulkItemsResult } from "@/types/students";

/**
 * Batch 36: logic ng bulk sa Company & department list. Ang pinipili ay ang COMPANY (hindi ang hilera, na isang
 * department). Mga id ang ipinapadala, hindi ang filter, kaya walang matatamaan na hindi mo nakita.
 */

/** Pareho sa CompanyBulkRunner.MAX ng server */
export const COMPANY_BULK_MAX = 500;

export interface NatureOption { id: number; name: string }

/** Isang company sa POST /companies/bulk/nature; natureId null = Clear; seen… = ang nakita (nilalaktawan kapag iba na) */
export interface NatureChange {
  id: number;
  natureId: number | null;
  natureOther: string | null;
  seenNatureId: number | null;
  seenNatureOther: string | null;
}

export interface NatureUndo { label: string; items: NatureChange[]; /** lumang "Other" na walang paliwanag: hindi na maibabalik */ lost: number }

export const companies = (n: number) => `${n} ${n === 1 ? "company" : "companies"}`;

/** "Tala Trading, Hiraya Inn, Malaya Bakeshop and 21 more" */
export function firstNames(list: CompanyMatch[]) {
  const shown = list.slice(0, 3).map((c) => c.name).join(", ");
  return list.length > 3 ? `${shown} and ${list.length - 3} more` : shown;
}

/** Ilan ang talagang gagawin sa isang takbo */
export const willRun = (n: number) => Math.min(n, COMPANY_BULK_MAX);

export function overLimit(n: number) {
  return n > COMPANY_BULK_MAX ? ` Only the first ${COMPANY_BULK_MAX} of ${n} will run. Run it again for the rest.` : "";
}

/** Buong company ang tinatamaan kahit isang department lang ang tumutugma sa filter */
export function wholeCompany(filtered: boolean) {
  return filtered ? " This applies to the whole company, including departments hidden by your filter." : "";
}

const squash = (v: string | null | undefined) => (v ?? "").trim().replace(/\s+/g, " ") || null;
const isOther = (id: number | null, natures: NatureOption[]) =>
  natures.find((n) => n.id === id)?.name.trim().toLowerCase() === "other";

function change(c: CompanyMatch, natureId: number | null, natureOther: string | null): NatureChange {
  return { id: c.id, natureId, natureOther, seenNatureId: c.natureId, seenNatureOther: c.natureOther };
}

export function setNature(list: CompanyMatch[], natureId: number, other: string): NatureChange[] {
  return list.map((c) => change(c, natureId, squash(other)));
}

export function clearNature(list: CompanyMatch[]): NatureChange[] {
  return list.map((c) => change(c, null, null));
}

/** Suggest nature: ang walang nature lang (at hindi naka-archive); parehong mungkahi ng company import */
export function suggestChanges(list: CompanyMatch[], natures: NatureOption[]) {
  const items: NatureChange[] = [];
  const counts = new Map<number, number>();
  let blank = 0;
  let kept = 0;
  for (const c of list) {
    if (c.natureId !== null || c.archived) { kept++; continue; }
    const id = suggestNatureId(c.name, natures);
    if (id === null) { blank++; continue; }
    items.push(change(c, id, null));
    counts.set(id, (counts.get(id) ?? 0) + 1);
  }
  return { items, blank, kept, byNature: natures.filter((n) => counts.has(n.id)).map((n) => ({ name: n.name, count: counts.get(n.id)! })) };
}

/** Ang baligtad ng mga nagtagumpay. Null kapag walang maibabalik. */
export function undoOf(label: string, sent: NatureChange[], result: BulkItemsResult, natures: NatureOption[]): NatureUndo | null {
  const ok = new Set(result.results.filter((r) => r.ok).map((r) => r.id));
  const items: NatureChange[] = [];
  let lost = 0;
  for (const s of sent) {
    if (!ok.has(s.id)) continue;
    // Bawal na sa rules ang "Other" na walang paliwanag
    if (isOther(s.seenNatureId, natures) && !squash(s.seenNatureOther)) { lost++; continue; }
    items.push({ id: s.id, natureId: s.seenNatureId, natureOther: s.seenNatureOther, seenNatureId: s.natureId, seenNatureOther: s.natureOther });
  }
  return items.length === 0 ? null : { label, items, lost };
}

/** Resulta bilang CSV: pangalan, nagawa o hindi, at ang dahilan (ligtas sa formula: toCsv) */
export function resultCsv(result: BulkItemsResult, doneLabel: string) {
  return toCsv(["Company", "Result", "Reason"], result.results.map((r) =>
    [r.name ?? `#${r.id}`, r.ok ? doneLabel : "Not done", r.reason ?? ""]));
}

/** "company-archive-results-2026-12-10-1425.csv" (oras ng device) */
export function resultFileName(action: string, now = new Date()) {
  const p = (n: number) => String(n).padStart(2, "0");
  return `company-${action}-results-${now.getFullYear()}-${p(now.getMonth() + 1)}-${p(now.getDate())}-${p(now.getHours())}${p(now.getMinutes())}.csv`;
}
