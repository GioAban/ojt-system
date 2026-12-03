import type { MoaState } from "@/lib/moa";

/** Batch 14: mga klase ng kulay ng MOA (token ng Batch 12: --chart-3 naghihintay, --chart-4 problema) */
export const MOA_TONE: Record<Exclude<MoaState, "valid">, string> = {
  expiring: "border-[var(--chart-3)]/60 bg-[var(--chart-3)]/15 text-foreground",
  expired: "border-[var(--chart-4)]/60 bg-[var(--chart-4)]/15 text-foreground",
  none: "border-dashed text-muted-foreground",
};

/** Kulay ng kaliwang guhit ng row */
export const MOA_BAR: Partial<Record<MoaState, string>> = {
  expiring: "shadow-[inset_3px_0_0_var(--chart-3)]",
  expired: "shadow-[inset_3px_0_0_var(--chart-4)]",
};

export const MOA_ROW_TINT: Partial<Record<MoaState, string>> = {
  expiring: "bg-[var(--chart-3)]/[0.06]",
  expired: "bg-[var(--chart-4)]/[0.07]",
};

