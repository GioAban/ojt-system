import { useEffect, useRef } from "react";
import { useSearchParams } from "react-router-dom";

/**
 * Tracking: ang tab, view, search, filter, page at bukas na student ay nasa URL, kaya ang Back/Forward,
 * ang refresh at ang "Back to tracking" ay bumabalik sa parehong puwesto.
 * Ang default na value ay hindi isinusulat (malinis ang URL).
 */

/** Binabasa ang isang value sa URL; ang hindi kilala ay ang default */
export function readParam<T extends string>(key: string, allowed: readonly T[], fallback: T): T {
  const raw = new URLSearchParams(window.location.search).get(key);
  return raw !== null && (allowed as readonly string[]).includes(raw) ? (raw as T) : fallback;
}

export function readText(key: string): string {
  return new URLSearchParams(window.location.search).get(key) ?? "";
}

export function readNumber(key: string, fallback: number, allowed?: readonly number[]): number {
  const raw = Number(new URLSearchParams(window.location.search).get(key));
  if (!Number.isInteger(raw) || raw < 1) return fallback;
  return allowed && !allowed.includes(raw) ? fallback : raw;
}

/** Isinusulat sa URL ang mga value (replace, walang bagong history entry); null o default = inaalis */
export function useUrlState(values: Record<string, string | number | null>, defaults: Record<string, string | number>) {
  const [, setParams] = useSearchParams();
  const serialized = JSON.stringify(values);
  const defaultsRef = useRef(defaults);
  useEffect(() => {
    const current: Record<string, string | number | null> = JSON.parse(serialized);
    setParams(
      (prev) => {
        const next = new URLSearchParams(prev);
        let changed = false;
        for (const [key, value] of Object.entries(current)) {
          const want = value === null || value === "" || value === defaultsRef.current[key] ? null : String(value);
          if (next.get(key) !== want) {
            changed = true;
            if (want === null) next.delete(key);
            else next.set(key, want);
          }
        }
        return changed ? next : prev;
      },
      { replace: true },
    );
  }, [serialized, setParams]);
}
