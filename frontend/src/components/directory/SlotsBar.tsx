import { CircleCheck, CircleDashed, CircleSlash, Hourglass } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Progress } from "@/components/ui/progress";
import { cn } from "@/lib/utils";
import { AVAILABILITY_LABEL, filledPercent, slotsText, type Availability } from "@/lib/directory";

const ICON = { OPEN: CircleCheck, ALMOST_FULL: Hourglass, FULL: CircleSlash, NO_SLOTS: CircleDashed } as const;

const TONE: Record<Availability, string> = {
  OPEN: "border-emerald-600/30 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300",
  ALMOST_FULL: "border-amber-600/30 bg-amber-500/10 text-amber-700 dark:text-amber-300",
  FULL: "border-border bg-muted text-muted-foreground",
  NO_SLOTS: "border-border bg-muted text-muted-foreground",
};

/** Badge na may icon at salita (hindi kulay lang ang batayan) */
export function AvailabilityBadge({ value, className }: { value: Availability; className?: string }) {
  const Icon = ICON[value];
  return (
    <Badge variant="outline" className={cn("gap-1", TONE[value], className)}>
      <Icon className="h-3.5 w-3.5" aria-hidden="true" />
      {AVAILABILITY_LABEL[value]}
    </Badge>
  );
}

/** Manipis na bar + "3 of 5 slots open" + badge; ang bar ay may sariling label para sa screen reader */
export function SlotsBar({
  slots,
  filled,
  open,
  availability,
  compact = false,
}: {
  slots: number;
  filled: number;
  open: number;
  availability: Availability;
  compact?: boolean;
}) {
  const text = slotsText(open, slots, !compact);
  return (
    <div className="flex min-w-0 flex-col gap-1.5">
      <div className="flex min-w-0 flex-wrap items-center justify-between gap-x-3 gap-y-1">
        <span className="text-sm font-medium tabular-nums">{text}</span>
        <AvailabilityBadge value={availability} />
      </div>
      {slots > 0 && (
        <Progress
          value={filledPercent(slots, filled)}
          aria-label={`${text}. ${Math.min(filled, slots)} of ${slots} taken.`}
          className={cn(
            "gap-0",
            availability === "FULL" && "[&_[data-slot=progress-indicator]]:bg-muted-foreground",
            availability === "ALMOST_FULL" && "[&_[data-slot=progress-indicator]]:bg-amber-500",
          )}
        />
      )}
    </div>
  );
}
