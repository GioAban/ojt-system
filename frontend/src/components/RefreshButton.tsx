import { RefreshCw } from "lucide-react";
import { Button } from "@/components/ui/button";
import { useConnection } from "@/offline/connection";
import { refreshAll, useRefreshState } from "@/lib/refresh";
import { cn } from "@/lib/utils";

/** Kinukuha ulit ang datos ng page; nananatili ang tab, filter, scroll at bukas na dialog */
export function RefreshButton() {
  const { online } = useConnection();
  const { refreshing } = useRefreshState();
  const label = !online ? "Refresh needs a connection" : refreshing ? "Refreshing…" : "Refresh data";

  return (
    <Button
      type="button"
      variant="ghost"
      size="icon"
      aria-label={label}
      title={label}
      disabled={!online || refreshing}
      onClick={refreshAll}
    >
      <RefreshCw className={cn("h-4 w-4", refreshing && "animate-spin")} />
    </Button>
  );
}
