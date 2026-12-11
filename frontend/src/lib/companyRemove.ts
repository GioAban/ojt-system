import { companies, COMPANY_BULK_MAX, firstNames, overLimit, willRun } from "@/lib/companyBulk";
import type { CompanyMatch } from "@/types/companyListing";

/** Batch 36: mga teksto at bantay ng Remove (walang Undo). Kapag higit sa 10, kailangang i-type ang bilang. */
export const TYPE_COUNT_ABOVE = 10;

export function removeText(targets: CompanyMatch[]) {
  const n = willRun(targets.length);
  return {
    count: n,
    title: n === 1 ? `Remove ${targets[0]?.name ?? "this company"}?` : `Remove ${companies(n)}?`,
    description: `This can't be undone. ${n === 1 ? "The company, all its departments and its skills are" : `${firstNames(targets.slice(0, COMPANY_BULK_MAX))}. The companies, all their departments and their skills are`} deleted.${overLimit(targets.length)}`,
    skipped: "Companies with students (also archived or past ones), student requests or signed MOA files are skipped. Archive those instead.",
    confirm: `Remove ${companies(n)}`,
  };
}

export const mustType = (n: number) => n > TYPE_COUNT_ABOVE;

/** Puwede nang pindutin ang Remove */
export const typedOk = (n: number, typed: string) => !mustType(n) || typed.trim() === String(n);
