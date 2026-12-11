import { isOtherNature, natureOtherError } from "@/lib/company";
import type { NatureChange, NatureOption } from "@/lib/companyBulk";
import type { BulkItemsResult } from "@/types/students";

/**
 * Batch 37 (e): ang maliit na editor ng Nature of business sa Company & department list.
 * Walang sariling patakaran: sa server ito ay ang bulk path ng Batch 36 na may isang company (CompanyNatures), at sa
 * form ay ang parehong mga suri ng Edit company (natureOtherError).
 */

/** Pareho sa CompanyNatures.NOT_FOUND ng server */
export const NATURE_NOT_FOUND = "Selected nature was not found.";
export const NATURE_SAVE_FAILED = "Couldn't change the nature of business. Try again.";

/** Ang laman ng form: "" = Not specified (opsyonal ang nature mula Batch 35) */
export interface NatureDraft { natureId: string; other: string }

/** Ang nature ng company ngayon, ayon sa system */
export interface NatureNow { id: number; natureId: number | null; natureOther: string | null }

/** Trim at isang espasyo; null kapag blangko (pareho sa CompanyNatures.cleanOther) */
const clean = (v: string | null | undefined) => (v ?? "").trim().replace(/\s+/g, " ") || null;

/** Ang "Other" na paliwanag ay binibilang lang kapag "Other" ang nature (pareho sa CompanyNatures.storedOther) */
const storedOther = (natures: NatureOption[], natureId: number | string | null, other: string | null | undefined) =>
  isOtherNature(natures, natureId) ? clean(other) : null;

export function natureDraftOf(c: NatureNow, natures: NatureOption[]): NatureDraft {
  const natureId = c.natureId === null ? "" : String(c.natureId);
  return { natureId, other: storedOther(natures, natureId, c.natureOther) ?? "" };
}

/** Null kapag puwedeng i-save */
export function natureDraftError(draft: NatureDraft, natures: NatureOption[]): string | null {
  if (draft.natureId === "") return null;
  if (!natures.some((n) => String(n.id) === draft.natureId)) return NATURE_NOT_FOUND;
  return natureOtherError(isOtherNature(natures, draft.natureId), draft.other);
}

/** Ang ipapadala sa POST /companies/bulk/nature (isang company); null kapag walang binago */
export function natureChangeOf(c: NatureNow, draft: NatureDraft, natures: NatureOption[]): NatureChange | null {
  const natureId = draft.natureId === "" ? null : Number(draft.natureId);
  const natureOther = storedOther(natures, draft.natureId, draft.other);
  const seenNatureOther = storedOther(natures, c.natureId, c.natureOther);
  if (natureId === c.natureId && natureOther === seenNatureOther) return null;
  return { id: c.id, natureId, natureOther, seenNatureId: c.natureId, seenNatureOther };
}

/** Ang ipapakita sa cell pagkatapos mag-save (pareho sa CompanyNatures.label): ang paliwanag kapag "Other" */
export function natureLabelOf(natures: NatureOption[], natureId: number | null, natureOther: string | null): string | null {
  if (natureId === null) return null;
  const n = natures.find((x) => x.id === natureId);
  if (!n) return null;
  return storedOther(natures, natureId, natureOther) ?? n.name;
}

/** 200 pero hindi nagawa (hal. naka-archive ang company, o may nagbago na): ang dahilan ng server */
export function natureSaveProblem(res: BulkItemsResult): string | null {
  if (res.done > 0) return null;
  return res.results.find((r) => !r.ok)?.reason ?? res.problems[0] ?? NATURE_SAVE_FAILED;
}
