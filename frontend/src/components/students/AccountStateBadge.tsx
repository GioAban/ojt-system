import { Ban, CircleDashed, KeyRound, MailQuestion, TimerOff, UserCheck, UserRoundCog, UserRoundPlus } from "lucide-react";
import { cn } from "@/lib/utils";
import type { AccountState } from "@/types/students";
import { ACCOUNT_STATE_HELP, ACCOUNT_STATE_LABEL } from "@/lib/accountState";

const ICON = {
  REGISTERED: UserCheck, NOT_REGISTERED: CircleDashed, IMPORTED: UserRoundPlus, TEMPORARY: KeyRound,
  EXPIRED: TimerOff, DISABLED: Ban,
  // Batch 22: tapos na ang setup, naghihintay ng verification
  VERIFY_EMAIL: MailQuestion, AWAITING_APPROVAL: UserRoundCog,
} as const;

/** Ang Registered ay walang badge maliban kung showRegistered (ito ang karaniwan) */
export function AccountStateBadge({ state, showRegistered = false, className }: {
  state: AccountState;
  showRegistered?: boolean;
  className?: string;
}) {
  if (state === "REGISTERED" && !showRegistered) return null;
  const Icon = ICON[state] ?? CircleDashed;
  return (
    <span title={ACCOUNT_STATE_HELP[state]}
      className={cn("inline-flex h-5 shrink-0 items-center gap-1 rounded-md border px-1.5 text-xs font-medium",
        state === "NOT_REGISTERED" && "border-dashed text-muted-foreground",
        state === "REGISTERED" && "text-muted-foreground",
        (state === "IMPORTED" || state === "TEMPORARY") && "border-[var(--chart-3)]/60 bg-[var(--chart-3)]/15",
        state === "EXPIRED" && "border-amber-400 bg-amber-50 text-amber-900 dark:bg-amber-950/40 dark:text-amber-200",
        state === "DISABLED" && "border-destructive/50 bg-destructive/10 text-destructive",
        state === "VERIFY_EMAIL" && "border-sky-400/60 bg-sky-50 text-sky-900 dark:bg-sky-950/40 dark:text-sky-200",
        state === "AWAITING_APPROVAL" && "border-amber-400 bg-amber-50 text-amber-900 dark:bg-amber-950/40 dark:text-amber-200",
        className)}>
      <Icon className="h-3 w-3" aria-hidden />
      {ACCOUNT_STATE_LABEL[state] ?? state}
    </span>
  );
}
