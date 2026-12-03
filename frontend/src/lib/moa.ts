// Batch 14: iisang tuntunin ng kalagayan ng MOA (kapareho ng service/MoaStatus.java).
// Ang "ngayon" ay ang petsa sa Asia/Manila, hindi ang orasan ng device.
// Valid ang MOA hanggang sa mismong petsa ng pagtatapos: ngayon = "Expires today" (dilaw), bukas = expired (pula).
import { useSyncExternalStore } from "react";

export const MOA_ZONE = "Asia/Manila";
export const MOA_DEFAULT_WARNING_DAYS = 60;
export const MOA_MIN_WARNING_DAYS = 7;
export const MOA_MAX_WARNING_DAYS = 180;

export type MoaState = "none" | "valid" | "expiring" | "expired";

const MANILA = new Intl.DateTimeFormat("en-CA", {
  timeZone: MOA_ZONE, year: "numeric", month: "2-digit", day: "2-digit",
});

/** YYYY-MM-DD sa Asia/Manila */
export function manilaToday(now: Date = new Date()): string {
  return MANILA.format(now);
}

function dayNumber(iso: string): number | null {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso.trim());
  if (!m) return null;
  const t = Date.UTC(Number(m[1]), Number(m[2]) - 1, Number(m[3]));
  return Number.isNaN(t) ? null : Math.round(t / 86_400_000);
}

/** Ilang araw pa bago matapos (negatibo = lumipas na); null kapag walang petsa o hindi mabasa */
export function moaDaysLeft(expiration: string | null | undefined, today: string = manilaToday()): number | null {
  if (!expiration) return null;
  const end = dayNumber(expiration);
  const now = dayNumber(today);
  return end === null || now === null ? null : end - now;
}

export function moaStateOf(daysLeft: number | null, warningDays: number): MoaState {
  if (daysLeft === null) return "none";
  if (daysLeft < 0) return "expired";
  if (daysLeft <= warningDays) return "expiring";
  return "valid";
}

/** Ang naka-save na halaga, o ang default kapag wala o labas sa saklaw */
export function validWarningDays(v: number | null | undefined): number {
  if (v === null || v === undefined || !Number.isInteger(v) || v < MOA_MIN_WARNING_DAYS || v > MOA_MAX_WARNING_DAYS) {
    return MOA_DEFAULT_WARNING_DAYS;
  }
  return v;
}

/** "Expired 3 days ago", "Expires today", "Expires in 12 days", "Valid" o "No MOA date" */
export function moaLabel(daysLeft: number | null, state: MoaState): string {
  if (state === "none" || daysLeft === null) return "No MOA date";
  if (state === "valid") return "Valid";
  if (state === "expired") {
    const d = -daysLeft;
    return d === 1 ? "Expired 1 day ago" : `Expired ${d} days ago`;
  }
  if (daysLeft === 0) return "Expires today";
  if (daysLeft === 1) return "Expires tomorrow";
  return `Expires in ${daysLeft} days`;
}

export interface MoaInfo {
  state: MoaState;
  daysLeft: number | null;
  label: string;
}

export function moaInfo(expiration: string | null | undefined, warningDays: number, today: string = manilaToday()): MoaInfo {
  const daysLeft = moaDaysLeft(expiration, today);
  const state = moaStateOf(daysLeft, warningDays);
  return { state, daysLeft, label: moaLabel(daysLeft, state) };
}

// ---------------------------------------------------------------------------
// Ang babala (araw) ng coordinator: galing sa server (listing at companies), iisa sa lahat ng view

let warning = MOA_DEFAULT_WARNING_DAYS;
const listeners = new Set<() => void>();

export function setMoaWarningDays(v: number | null | undefined) {
  const next = validWarningDays(v);
  if (next === warning) return;
  warning = next;
  listeners.forEach((l) => l());
}

function subscribe(l: () => void) {
  listeners.add(l);
  return () => listeners.delete(l);
}

export function useMoaWarningDays(): number {
  return useSyncExternalStore(subscribe, () => warning, () => warning);
}
