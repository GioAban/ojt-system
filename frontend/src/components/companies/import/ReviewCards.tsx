import { ChevronRight } from "lucide-react";
import { cn } from "@/lib/utils";
import type { RowState, Nature, ReviewRow, Status } from "@/lib/companyImport";
import { NatureText, StatusChip } from "./parts";

/**
 * Batch 35: ang review ng company import sa phone: isang card bawat row. Ang pag-tap ay nagbubukas ng bottom sheet
 * (RowSheet); ang checkbox ay hiwalay (hindi nagbubukas ng sheet).
 */
export function ReviewCards({ rows, statusOf, natures, selected, onToggle, onOpen }: {
  rows: ReviewRow[];
  statusOf: (id: string) => RowState | undefined;
  natures: Nature[];
  selected: Set<string>;
  onToggle: (id: string) => void;
  onOpen: (id: string) => void;
}) {
  return (
    <ul className="flex flex-col gap-2">
      {rows.map((r) => {
        const c = statusOf(r.id);
        const status: Status = c?.status ?? "READY";
        return (
          <li key={r.id} className={cn("flex items-stretch rounded-xl border bg-card", selected.has(r.id) && "border-primary ring-1 ring-primary/40")}>
            <label className="flex shrink-0 items-start px-3 pt-4">
              <input type="checkbox" className="h-5 w-5 accent-primary" aria-label={`Select line ${r.line}`}
                checked={selected.has(r.id)} onChange={() => onToggle(r.id)} />
            </label>
            <button type="button" onClick={() => onOpen(r.id)}
              className="flex min-w-0 flex-1 items-center gap-2 py-3 pr-3 text-left focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring rounded-r-xl">
              <span className="flex min-w-0 flex-1 flex-col gap-1">
                <span className={cn("line-clamp-2 text-sm font-medium", status === "EXCLUDED" && "text-muted-foreground line-through")}>
                  {r.name || <span className="text-destructive">No company name</span>}
                </span>
                <span className="truncate text-xs text-muted-foreground">{r.address || "No address"}</span>
                <span className="truncate text-xs">{r.supervisorName || <span className="text-destructive">No supervisor</span>}
                  {r.supervisorPosition ? <span className="text-muted-foreground"> · {r.supervisorPosition}</span> : null}</span>
                <span className="flex flex-wrap items-center gap-2 pt-1">
                  <StatusChip status={status} />
                  <NatureText row={r} natures={natures} />
                  <span className="text-xs text-muted-foreground">Line {r.line}</span>
                </span>
                {c?.messages[0] && status !== "EXCLUDED" && (
                  <span className="line-clamp-2 text-xs text-amber-800 dark:text-amber-300">{c.messages[0].text}</span>
                )}
              </span>
              <ChevronRight className="h-4 w-4 shrink-0 text-muted-foreground" aria-hidden />
            </button>
          </li>
        );
      })}
    </ul>
  );
}
