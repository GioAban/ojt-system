/** Iisang paraan ng pagsulat ng numero sa axis, tooltip at table ng lahat ng chart */

export type Unit = "count" | "percent" | "hours";

const compactFmt = new Intl.NumberFormat(undefined, { notation: "compact", maximumFractionDigits: 1 });
const countFmt = new Intl.NumberFormat(undefined, { maximumFractionDigits: 0 });
const hoursFmt = new Intl.NumberFormat(undefined, { maximumFractionDigits: 1 });

/** 1234 -> "1,234" */
export function formatCount(v: number) {
  return countFmt.format(v);
}

/** Axis: 1200 -> "1.2K" para hindi maputol */
export function formatAxis(v: number) {
  return compactFmt.format(v);
}

/** 58 -> "58%"; isang decimal lang kapag mas mababa sa 10 */
export function formatPercent(v: number | null | undefined) {
  if (v == null || !Number.isFinite(v)) return "–";
  const r = Math.abs(v) < 10 ? Math.round(v * 10) / 10 : Math.round(v);
  return `${r}%`;
}

/** 1234.5 -> "1,234.5 hrs" */
export function formatHours(v: number) {
  return `${hoursFmt.format(v)} hrs`;
}

export function formatValue(v: number, unit: Unit = "count") {
  if (unit === "percent") return formatPercent(v);
  if (unit === "hours") return formatHours(v);
  return formatCount(v);
}

/** part ÷ whole × 100, buong numero; 0 kapag walang whole */
export function percentOf(part: number, whole: number) {
  return whole > 0 ? Math.round((part / whole) * 100) : 0;
}

/** "2026-02-02" -> "Feb 2" */
export function formatWeek(iso: string) {
  const d = new Date(`${iso}T00:00:00`);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleDateString(undefined, { month: "short", day: "numeric" });
}

/** Mahabang label sa axis: pinaiikli na may "…" */
export function shorten(max: number) {
  return (v: string) => (typeof v === "string" && v.length > max ? `${v.slice(0, max - 1)}…` : v);
}
