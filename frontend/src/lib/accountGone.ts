import axios from "axios";
import { logoutAndClear } from "@/offline/logout";

/**
 * Batch 24: ang server ay sumasagot ng 401 ACCOUNT_GONE kapag ang student na naka-sign in ay wala na (hal. binura ng
 * "Reset data" ng semester). Nililinis ang session at ang datos sa device (gaya ng logout) at binubuksan ang sign-in
 * na may "Please sign in again.".
 */

export const ACCOUNT_GONE = "ACCOUNT_GONE";
export const ACCOUNT_GONE_MESSAGE = "Please sign in again.";
const NOTICE_KEY = "signInNotice";

export function isAccountGone(error: unknown): boolean {
  if (!axios.isAxiosError(error) || error.response?.status !== 401) return false;
  const header = error.response.headers?.["x-auth-error"];
  const data = error.response.data as { code?: unknown } | undefined;
  return header === ACCOUNT_GONE || (typeof data === "object" && data !== null && data.code === ACCOUNT_GONE);
}

let handling = false;
const listeners = new Set<() => void>();

function storeNotice(message: string | null) {
  try {
    if (message) sessionStorage.setItem(NOTICE_KEY, message);
    else sessionStorage.removeItem(NOTICE_KEY);
  } catch {
    // walang storage
  }
  listeners.forEach((l) => l());
}

/**
 * Isang beses lang kahit maraming request ang sabay na bumalik. Itinatabi ang paalala BAGO at PAGKATAPOS linisin
 * ang device: maaaring lumipat na sa sign-in page ang app (wala nang token) bago pa matapos ang paglilinis.
 */
export async function signOutGone(go: (path: string) => void = (p) => window.location.replace(p)): Promise<void> {
  if (handling) return;
  handling = true;
  storeNotice(ACCOUNT_GONE_MESSAGE);
  // Ang paglilinis ng device (IndexedDB) ay maaaring mabagal o maipit: hindi hinihintay nang higit sa CLEAN_WAIT_MS.
  // Ang session mismo (localStorage) ay inaalis agad kahit hindi pa tapos ang paglilinis.
  const cleaning = logoutAndClear().catch(() => undefined);
  await Promise.race([cleaning, new Promise((r) => setTimeout(r, CLEAN_WAIT_MS))]);
  try {
    localStorage.clear();
  } catch {
    // walang storage
  }
  storeNotice(ACCOUNT_GONE_MESSAGE);
  go("/login");
}

/** Pinakamatagal na hinihintay ang paglilinis bago pumunta sa sign-in */
export const CLEAN_WAIT_MS = 3000;

/** Para sa sign-in page (useSyncExternalStore): lumalabas kahit nauna nang nabuksan ang page */
export function subscribeSignInNotice(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

export function peekSignInNotice(): string | undefined {
  try {
    return sessionStorage.getItem(NOTICE_KEY) ?? undefined;
  } catch {
    return undefined;
  }
}

/** Binubura kapag nag-sign in na ang user */
export function clearSignInNotice() {
  storeNotice(null);
}

/** Para lang sa test */
export function resetAccountGoneForTest() {
  handling = false;
}
