import { Check, Sparkles } from "lucide-react";
import { cn } from "@/lib/utils";
import { NATURE_NOT_SPECIFIED } from "@/lib/company";
import type { Nature, ReviewRow, Status } from "@/lib/companyImport";
import { STATUS_LABEL } from "@/lib/companyImportView";

/**
 * Batch 35: maliliit na bahagi ng review ng company import (status at nature), pareho sa desktop at phone.
 */

const STATUS_CLASS: Record<Status, string> = {
  READY: "bg-emerald-50 text-emerald-800 ring-emerald-600/20 dark:bg-emerald-950 dark:text-emerald-200",
  ATTENTION: "bg-amber-50 text-amber-900 ring-amber-600/30 dark:bg-amber-950 dark:text-amber-200",
  DUPLICATE: "bg-sky-50 text-sky-900 ring-sky-600/20 dark:bg-sky-950 dark:text-sky-200",
  EXCLUDED: "bg-muted text-muted-foreground ring-border",
};

export function StatusChip({ status, className }: { status: Status; className?: string }) {
  return (
    <span className={cn("inline-flex items-center whitespace-nowrap rounded-full px-2 py-0.5 text-xs font-medium ring-1 ring-inset",
      STATUS_CLASS[status], className)}>
      {STATUS_LABEL[status]}
    </span>
  );
}

/** Ang ipinapakitang nature ng row: kumpirmado, mungkahi (dashed), hindi tugma (pula), o Not specified */
export function NatureText({ row, natures }: { row: ReviewRow; natures: Nature[] }) {
  if (row.natureId != null) {
    const n = natures.find((x) => x.id === row.natureId);
    const label = n ? (n.name.trim().toLowerCase() === "other" && row.natureOther.trim() ? row.natureOther.trim() : n.name) : "Unknown";
    if (row.natureSuggested) {
      return (
        <span className="inline-flex items-center gap-1 rounded-full border border-dashed border-primary/60 px-2 py-0.5 text-xs text-primary"
          title="Suggested. Not saved until you confirm it.">
          <Sparkles className="h-3 w-3" aria-hidden /> {label}?
        </span>
      );
    }
    return <span className="inline-flex items-center gap-1 text-sm"><Check className="h-3 w-3 text-muted-foreground" aria-hidden />{label}</span>;
  }
  if (row.natureText.trim()) return <span className="text-sm text-destructive">{row.natureText}</span>;
  return <span className="text-sm text-muted-foreground">{NATURE_NOT_SPECIFIED}</span>;
}
