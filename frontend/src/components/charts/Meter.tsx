import type React from "react";
import { Progress } from "@/components/ui/progress";
import { TONE, type Tone } from "@/lib/charts/config";

/** Hiwalay sa charts.tsx para hindi madala ang Recharts sa unang labas ng Dashboard */
/** Bahagi ng kabuuan bilang bar (shadcn Progress) */
export function Meter({ value, max, label, tone = "series" }: { value: number; max: number; label: string; tone?: Tone }) {
  const pct = max > 0 ? Math.min(100, Math.round((value / max) * 100)) : 0;
  return (
    <Progress value={pct} aria-label={label} style={{ "--meter": TONE[tone] } as React.CSSProperties}
      className="gap-0 [&_[data-slot=progress-indicator]]:bg-[var(--meter)] [&_[data-slot=progress-track]]:h-2" />
  );
}
