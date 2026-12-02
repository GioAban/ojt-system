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
  title: string;
  pending: boolean;
  onChange: (status: TrackingStatus) => void;
  /** Bubukas ang View work (preview + pag-check) */
  onView: () => void;
}

/**
 * Maliit na status sa Weekly at DTR panel (Batch 11): ang icon ay bubukas sa View work (preview at mga aksyon),
 * ang ▾ ay para sa mabilis na pagpapalit ng status. Iisa para sa dalawang panel.
 */
export function StatusIconButton({ status, title, pending, onChange, onView }: Props) {
  const config = STATUS_CONFIG[status];
  return (
    <div className={cn("flex h-7 shrink-0 items-stretch rounded-md border pointer-coarse:h-9", config.chipClass, pending && "opacity-40")}>
      <button
        type="button"
        disabled={pending}
        title={`${title}: ${config.label}. Open to check`}
        aria-label={`${title}: ${config.label}. Open to check`}
        onClick={onView}
        className="flex w-7 items-center justify-center rounded-l-md outline-none hover:brightness-95 focus-visible:ring-2 focus-visible:ring-ring pointer-coarse:w-9 dark:hover:brightness-125"
      >
        <config.Icon className="h-3.5 w-3.5" />
      </button>
      <DropdownMenu>
        <DropdownMenuTrigger
          disabled={pending}
          aria-label={`${title}: change status`}
          title="Change status"
          className="flex w-3.5 items-center justify-center rounded-r-md border-l border-current/20 outline-none hover:brightness-95 focus-visible:ring-2 focus-visible:ring-ring pointer-coarse:w-5 dark:hover:brightness-125"
        >
          <ChevronDown className="h-2.5 w-2.5 opacity-60" />
        </DropdownMenuTrigger>
        <DropdownMenuContent align="start">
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
