/**
 * Batch 22: ang waiting token (tapos na ang setup, naghihintay ng verification). Nasa sessionStorage lang, kagaya ng
 * setup token: hindi ito session at hindi dapat maiwan sa device.
 */
import type { VerificationMode } from "@/lib/verification";

export interface WaitingSession {
  token: string;
  mode: VerificationMode;
  email: string;
  firstName: string;
  linkSent: boolean;
}

const KEY = "ojt-waiting-session";

export function saveWaitingSession(s: WaitingSession) {
  try {
    sessionStorage.setItem(KEY, JSON.stringify(s));
  } catch {
    // walang storage: gagana pa rin ang page habang bukas
  }
}

export function loadWaitingSession(): WaitingSession | null {
  try {
    const raw = sessionStorage.getItem(KEY);
    if (!raw) return null;
    const v = JSON.parse(raw) as Partial<WaitingSession>;
    if (typeof v.token !== "string" || !v.token) return null;
    return {
      token: v.token,
      mode: v.mode === "MANUAL" ? "MANUAL" : "EMAIL",
      email: typeof v.email === "string" ? v.email : "",
      firstName: typeof v.firstName === "string" ? v.firstName : "",
      linkSent: v.linkSent === true,
    };
  } catch {
    return null;
  }
}

export function clearWaitingSession() {
  try {
    sessionStorage.removeItem(KEY);
  } catch {
    // wala
  }
}
