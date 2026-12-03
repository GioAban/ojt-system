import { ChevronDown, ChevronRight } from "lucide-react";
import { cn } from "@/lib/utils";

/**
 * Batch 13: hanay ng pangkat (hal. "ABC Corp · 2 departments · 4 students"), natitiklop.
 * as="tr" sa table (colSpan), as="li" sa listahan ng phone.
 */
export function GroupHeader({ as = "tr", colSpan = 1, label, detail, collapsed, continued, onToggle }: {
  as?: "tr" | "li";
  colSpan?: number;
  label: string;
  detail: string;
  collapsed: boolean;
  continued?: boolean;
  onToggle: () => void;
}) {
  const button = (
    <button type="button" onClick={onToggle} aria-expanded={!collapsed}
      className="flex w-full items-center gap-2 px-3 py-2 text-left text-sm hover:bg-muted/60 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring">
      {collapsed ? <ChevronRight className="h-4 w-4 shrink-0" aria-hidden /> : <ChevronDown className="h-4 w-4 shrink-0" aria-hidden />}
      <span className="min-w-0 break-words font-semibold">{label}</span>
      <span className="shrink-0 text-xs text-muted-foreground">
        · {detail}{continued ? " (continued)" : ""}
      </span>
    </button>
  );
  if (as === "li") return <li className={cn("border-b bg-muted/40")}>{button}</li>;
  return (
    <tr className="border-b bg-muted/40">
      <td colSpan={colSpan} className="p-0">{button}</td>
    </tr>
  );
}
