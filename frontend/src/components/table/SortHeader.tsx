import { ArrowDown, ArrowUp, ArrowUpDown } from "lucide-react";
import type { SortKey } from "@/hooks/useTableView";

/**
 * Batch 13: pamagat ng column na pinipindot para ayusin (pataas → pababa → default). Shift+pindot = "Then by".
 * Ang th mismo ang may aria-sort (ariaSort sa useTableView).
 */
export function SortHeader({ label, field, sort, onSort }: {
  label: string;
  field: string;
  sort: SortKey[];
  onSort: (field: string, additive: boolean) => void;
}) {
  const index = sort.findIndex((k) => k.field === field);
  const key = index >= 0 ? sort[index] : null;
  const dir = key ? (key.desc ? "Z to A, newest or largest first" : "A to Z, oldest or smallest first") : "not sorted";
  return (
    <button type="button" onClick={(e) => onSort(field, e.shiftKey)}
      className="inline-flex items-center gap-1 rounded text-left hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
      title="Sort by this column (Shift+click: then by)" aria-label={`${label}: ${dir}. Sort`}>
      {label}
      {key ? (key.desc ? <ArrowDown className="h-3 w-3 shrink-0" /> : <ArrowUp className="h-3 w-3 shrink-0" />)
        : <ArrowUpDown className="h-3 w-3 shrink-0 opacity-50" />}
      {key && sort.length > 1 && <span className="text-[10px] tabular-nums text-muted-foreground">{index + 1}</span>}
    </button>
  );
}
