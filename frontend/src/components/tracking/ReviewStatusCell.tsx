import { Check, ChevronDown } from "lucide-react";
import { cn } from "@/lib/utils";
import type { TrackingStatus } from "@/types/tracking";
import { STATUS_CONFIG, STATUS_ORDER } from "@/components/tracking/statusConfig";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";

interface Props {
  status: TrackingStatus;
  /** Dagdag na teksto sa chip, hal. "120h" o "Good" */
  detail?: string;
  title: string;
  pending: boolean;
  onChange: (status: TrackingStatus) => void;
  /** Bubukas ang View work (preview + pag-check) */
  onView: () => void;
}

/**
 * Chip ng status na may dalawang bahagi (Batch 11):
 * - ang chip mismo: bubukas ang View work (preview ng ipinasa at mga aksyon), anuman ang status;
 * - ang ▾: mabilis na pagpapalit ng status nang hindi binubuksan.
 */
export function ReviewStatusCell({ status, detail, title, pending, onChange, onView }: Props) {
  const config = STATUS_CONFIG[status];
  const text = detail ? `${config.short} · ${detail}` : config.short;
  const tooltip =
    status === "ASSIGNED"
      ? `${title}: ${config.label} (nothing submitted yet)`
      : `${title}: ${config.label}${detail ? ` · ${detail}` : ""}`;

  return (
    <div className={cn("flex h-6 w-full items-stretch rounded-md border text-[11px] font-medium pointer-coarse:h-8", config.chipClass, pending && "opacity-40")}>
      <button
        type="button"
        disabled={pending}
        title={`${tooltip}. Open to check`}
        aria-label={`${tooltip}. Open to check`}
        onClick={onView}
        className="min-w-0 flex-1 truncate rounded-l-md px-1.5 text-left outline-none hover:brightness-95 focus-visible:ring-2 focus-visible:ring-ring dark:hover:brightness-125"
      >
        {text}
      </button>
      <DropdownMenu>
        <DropdownMenuTrigger
          disabled={pending}
          aria-label={`${title}: change status`}
          title="Change status"
          className="flex w-4 shrink-0 items-center justify-center rounded-r-md border-l border-current/20 outline-none hover:brightness-95 focus-visible:ring-2 focus-visible:ring-ring pointer-coarse:w-6 dark:hover:brightness-125"
        >
          <ChevronDown className="h-2.5 w-2.5 opacity-60" />
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end">
          {STATUS_ORDER.map((option) => {
            const optionConfig = STATUS_CONFIG[option];
            return (
              <DropdownMenuItem
                key={option}
                className="gap-2"
                onClick={() => {
                  if (option !== status) onChange(option);
                }}
              >
                <optionConfig.Icon className={cn("h-4 w-4", optionConfig.iconClass)} />
                <span className="flex-1">{optionConfig.label}</span>
                {option === status && <Check className="h-4 w-4 text-muted-foreground" />}
              </DropdownMenuItem>
            );
          })}
        </DropdownMenuContent>
      </DropdownMenu>
    </div>
  );
}
