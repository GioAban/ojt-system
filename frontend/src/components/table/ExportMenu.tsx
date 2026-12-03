import { useState } from "react";
import { Download } from "lucide-react";
import { notify } from "@/lib/notify";
import { buttonVariants } from "@/components/ui/button";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";

export type ExportKind = "xlsx" | "csv" | "csv-all";

/**
 * Batch 13: iisang "Export" na menu: Excel (mga nakikitang column), CSV (mga nakikitang column) at CSV (lahat ng
 * column). Lahat ng tumutugma sa filter at ayos (hindi lang ang pahina), ginagawa sa server.
 */
export function ExportMenu({ onExport, disabled, disabledReason }: {
  onExport: (kind: ExportKind) => Promise<void>;
  disabled?: boolean;
  disabledReason?: string;
}) {
  const [busy, setBusy] = useState(false);
  async function run(kind: ExportKind) {
    setBusy(true);
    try {
      await onExport(kind);
    } catch (err) {
      notify.error(err instanceof Error ? err.message : "Couldn't download the file.");
    } finally {
      setBusy(false);
    }
  }
  return (
    <DropdownMenu>
      <DropdownMenuTrigger disabled={disabled || busy} title={disabled ? disabledReason : "Download the list"}
        className={buttonVariants({ variant: "outline", size: "sm" })}>
        <Download className="h-3.5 w-3.5" /> {busy ? "Preparing..." : "Export"}
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="min-w-56">
        <DropdownMenuItem onClick={() => void run("xlsx")}>Excel (shown columns)</DropdownMenuItem>
        <DropdownMenuItem onClick={() => void run("csv")}>CSV (shown columns)</DropdownMenuItem>
        <DropdownMenuItem onClick={() => void run("csv-all")}>CSV (all columns)</DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
