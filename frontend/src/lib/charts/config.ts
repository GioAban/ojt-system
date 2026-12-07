import type { ChartConfig } from "@/components/ui/chart";

/**
 * Iisang kahulugan ng kulay sa LAHAT ng chart (Dashboard at Analytics). Mga token lang (--chart-1..5, may sariling
 * hakbang sa light at dark sa index.css), kaya pareho ang kulay ng parehong status kahit saang chart:
 * 1 pangunahing serye / in progress, 2 tapos o maayos, 3 naghihintay, 4 may problema, 5 hindi pa nagsisimula o target.
 */
export const TONE = {
  series: "var(--chart-1)",
  good: "var(--chart-2)",
  waiting: "var(--chart-3)",
  problem: "var(--chart-4)",
  neutral: "var(--chart-5)",
} as const;
export type Tone = keyof typeof TONE;

/** Status ng isinumite (requirements, DTR, weekly reports, evaluations) */
export const SUBMISSION_STATUS = {
  checked: { label: "Checked", color: TONE.good },
  forChecking: { label: "For checking", color: TONE.waiting },
  invalid: { label: "Needs revision", color: TONE.problem },
  missing: { label: "Not submitted", color: TONE.neutral },
} satisfies ChartConfig;
export const SUBMISSION_KEYS = ["checked", "forChecking", "invalid", "missing"] as const;

/** On time / late / missing / not yet due */
export const TIMING = {
  onTime: { label: "On time", color: TONE.good },
  late: { label: "Late", color: TONE.waiting },
  missing: { label: "Missing", color: TONE.problem },
  notYetDue: { label: "Not yet due", color: TONE.neutral },
} satisfies ChartConfig;
export const TIMING_KEYS = ["onTime", "late", "missing", "notYetDue"] as const;

/**
 * Kulay ayon sa susi ng isang Slice (galing sa backend: "For Approval" -> "forApproval", "PENDING" -> "pending").
 * Ang hindi kilala ay pangunahing serye.
 */
const STATUS_TONE: Record<string, Tone> = {
  // Placement status
  forApproval: "neutral",
  approved: "waiting",
  deployed: "series",
  completed: "good",
  // Batch 16: kalagayan ng account (kapalit ng Registrations)
  REGISTERED: "good",
  IMPORTED: "waiting",
  TEMPORARY: "waiting",
  EXPIRED: "problem",
  // Batch 22: tapos na ang setup, naghihintay ng verification
  VERIFY_EMAIL: "waiting",
  AWAITING_APPROVAL: "waiting",
  NOT_REGISTERED: "neutral",
  DISABLED: "problem",
  ARCHIVED: "neutral",
  // Company requests (Batch 19: wala nang applications)
  pending: "waiting",
  accepted: "good",
  rejected: "problem",
  cancelled: "neutral",
  canceled: "neutral",
  withdrawn: "neutral",
  merged: "neutral",
  // Predicted employability
  high: "good",
  average: "waiting",
  low: "problem",
  // Hours buckets
  b0: "problem",
  b25: "waiting",
  b50: "waiting",
  b75: "series",
  b100: "good",
  none: "neutral",
};

export function toneOf(key: string): Tone {
  return STATUS_TONE[key] ?? "series";
}

/** Config ng mga Slice na may status: label galing sa datos, kulay ayon sa kahulugan */
export function statusConfig(slices: { key: string; label: string }[], valueLabel = "Count"): ChartConfig {
  const config: ChartConfig = { value: { label: valueLabel } };
  for (const s of slices) config[s.key] = { label: s.label, color: TONE[toneOf(s.key)] };
  return config;
}

/** Isang serye (bar, area): laging pangunahing kulay */
export function single(key: string, label: string, tone: Tone = "series"): ChartConfig {
  return { [key]: { label, color: TONE[tone] } };
}

/** Taas ng chart bawat laki at lapad ng screen (pareho sa lahat ng card) */
export const CHART_HEIGHT = {
  sm: "h-[180px] sm:h-[200px]",
  md: "h-[220px] sm:h-[240px] xl:h-[260px]",
  lg: "h-[260px] sm:h-[300px] xl:h-[320px]",
} as const;
export type ChartSize = keyof typeof CHART_HEIGHT;

/** Pahalang na bar: taas ayon sa dami ng row (may hangganan; lampas ay nag-i-scroll sa loob ng card) */
export function barsHeight(rows: number) {
  return Math.min(420, Math.max(140, rows * 28 + 40));
}

/** Pareho sa lahat ng axis */
export const AXIS = { tickLine: false, axisLine: false, tickMargin: 8, fontSize: 12 } as const;
export const Y_WIDTH = 40;
export const RADIUS = 4;

/** Ang laman ng grid ng isang section (pareho sa Dashboard at Analytics) */
export const CHART_GRID = "grid gap-4 md:grid-cols-2 xl:grid-cols-3";
