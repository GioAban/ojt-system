import { AlertTriangle, CalendarX2, CalendarOff } from "lucide-react";
import { cn } from "@/lib/utils";
import { type MoaInfo, moaInfo, useMoaWarningDays } from "@/lib/moa";
import { MOA_TONE } from "@/lib/moaStyles";

/**
 * Batch 14: kalagayan ng MOA bilang teksto at icon (hindi kulay lang). Ang dilaw at pula ay ang
 * mga token ng Batch 12 (--chart-3 naghihintay, --chart-4 problema). Ang valid ay walang badge maliban
 * kung showValid; ang walang petsa ay "No MOA date" (hindi kailanman pula).
 */
const ICON = { expiring: AlertTriangle, expired: CalendarX2, none: CalendarOff } as const;

export function MoaBadge({ info, showValid = false, hideNone = false, className }: {
  info: MoaInfo;
  showValid?: boolean;
  hideNone?: boolean;
  className?: string;
}) {
  if (info.state === "valid") {
    if (!showValid) return null;
    return (
      <span className={cn("inline-flex items-center rounded-full border px-1.5 text-[11px] leading-5 text-muted-foreground", className)}>
        Valid
      </span>
    );
  }
  if (info.state === "none" && hideNone) return null;
  const Icon = ICON[info.state];
  return (
    <span className={cn("inline-flex items-center gap-1 whitespace-nowrap rounded-full border px-1.5 text-[11px] font-medium leading-5",
      MOA_TONE[info.state], className)}>
      <Icon className="h-3 w-3 shrink-0" aria-hidden />
      {info.label}
    </span>
  );
}

/** Badge mula sa petsa ng pagtatapos, gamit ang babala ng coordinator */
export function MoaExpiryBadge({ expiration, showValid, hideNone, className }: {
  expiration: string | null | undefined;
  showValid?: boolean;
  hideNone?: boolean;
  className?: string;
}) {
  const warn = useMoaWarningDays();
  return <MoaBadge info={moaInfo(expiration, warn)} showValid={showValid} hideNone={hideNone} className={className} />;
}

/** Paliwanag ng mga kulay */
export function MoaLegend({ warningDays, className }: { warningDays: number; className?: string }) {
  return (
    <p className={cn("flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-muted-foreground", className)}>
      <span className="inline-flex items-center gap-1.5">
        <span className="h-3 w-1 rounded-sm bg-[var(--chart-3)]" aria-hidden />
        Expires within {warningDays} days
      </span>
      <span className="inline-flex items-center gap-1.5">
        <span className="h-3 w-1 rounded-sm bg-[var(--chart-4)]" aria-hidden />
        Expired
      </span>
      <span>No colour: valid or no MOA date</span>
      <span>Dates are in Philippine time.</span>
    </p>
  );
}
