import { MapPinIcon } from "lucide-react";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

/** Ang mensahe sa tabi ng lumang tinype na address */
export const OLD_ADDRESS_NOTE = "This address was typed before the new format.";

/**
 * Batch 29: banayad na paalala (hindi pinipilit) sa tabi ng lumang tinype na address. Ipinapakita lang sa may
 * karapatang mag-edit: ang student sa sariling Profile at ang coordinator.
 */
export function UpdateAddressNudge({
  onUpdate,
  className,
  compact,
}: {
  onUpdate?: () => void;
  className?: string;
  /** Maliit (para sa table cell) */
  compact?: boolean;
}) {
  return (
    <div className={cn("flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-muted-foreground", className)}>
      <span className="inline-flex items-center gap-1">
        <MapPinIcon className="h-3.5 w-3.5 shrink-0" aria-hidden />
        {compact ? "Old format." : OLD_ADDRESS_NOTE}
      </span>
      {onUpdate && (
        <Button type="button" variant="link" size="sm" className="h-auto p-0 text-xs" onClick={onUpdate}>
          Update address
        </Button>
      )}
    </div>
  );
}
