/**
 * Draft ng registration form (Join): para hindi mawala ang tinype kapag nag-refresh, pinindot ang Back, o binuksan
 * ang Privacy Notice sa parehong tab. Nasa sessionStorage lang (nawawala kapag isinara ang tab), 30 minuto lang
 * mula sa huling pagbabago, at nabubura kapag naipasa, kapag sarado/expired ang link, at sa logout.
 * HINDI kailanman sine-save ang password, confirm password, o ang honeypot.
 * Google (Batch 10): ang ticket at email galing sa "Continue with Google" ay kasama hanggang mag-expire ang ticket
 * (15 minuto); pagkatapos ay binubura ito at pipindutin ulit ang Google button.
 */

export interface JoinGoogle {
  ticket: string;
  email: string;
  /** ISO na oras kung kailan mag-e-expire ang ticket */
  expiresAt: string;
}

export interface JoinDraft {
  studentNumber: string;
  lastname: string;
  firstname: string;
  middleInitial: string;
  year: string;
  gender: string;
  email: string;
  privacyAccepted: boolean;
  google?: JoinGoogle | null;
}

const PREFIX = "ojt-join-draft:";
export const DRAFT_MINUTES = 30;
const FIELDS: (keyof JoinDraft)[] = ["studentNumber", "lastname", "firstname", "middleInitial", "year", "gender", "email"];

/** Maikling hash ng token (FNV-1a), para hindi ang mismong link ang nasa key */
function keyFor(token: string) {
  let h = 0x811c9dc5;
  for (let i = 0; i < token.length; i++) {
    h ^= token.charCodeAt(i);
    h = Math.imul(h, 0x01000193) >>> 0;
  }
  return PREFIX + h.toString(16).padStart(8, "0");
}

export function loadJoinDraft(token: string): JoinDraft | null {
  if (!token) return null;
  try {
    const raw = window.sessionStorage.getItem(keyFor(token));
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<JoinDraft> & { savedAt?: number };
    if (!parsed.savedAt || Date.now() - parsed.savedAt > DRAFT_MINUTES * 60_000) {
      window.sessionStorage.removeItem(keyFor(token));
      return null;
    }
    const out: JoinDraft = { studentNumber: "", lastname: "", firstname: "", middleInitial: "", year: "", gender: "", email: "", privacyAccepted: false };
    for (const f of FIELDS) {
      const v = parsed[f];
      if (typeof v === "string") (out[f] as string) = v.slice(0, 255);
    }
    out.privacyAccepted = parsed.privacyAccepted === true;
    out.google = validGoogle(parsed.google);
    const empty = FIELDS.every((f) => !out[f]) && !out.privacyAccepted && !out.google;
    return empty ? null : out;
  } catch {
    return null;
  }
}

/** Sine-save lang ang hindi sensitibong field; walang laman = binubura */
export function saveJoinDraft(token: string, form: JoinDraft) {
  if (!token) return;
  try {
    const google = validGoogle(form.google);
    const data: Record<string, unknown> = { savedAt: Date.now(), privacyAccepted: form.privacyAccepted, google };
    for (const f of FIELDS) data[f] = form[f];
    const empty = FIELDS.every((f) => !form[f]) && !form.privacyAccepted && !google;
    if (empty) window.sessionStorage.removeItem(keyFor(token));
    else window.sessionStorage.setItem(keyFor(token), JSON.stringify(data));
  } catch {
    // walang storage (private mode): gumagana pa rin ang form, walang draft lang
  }
}

/** Ang Google ticket kapag buo at hindi pa expired; kung hindi ay null */
export function validGoogle(value: unknown): JoinGoogle | null {
  if (!value || typeof value !== "object") return null;
  const g = value as Partial<JoinGoogle>;
  if (typeof g.ticket !== "string" || typeof g.email !== "string" || typeof g.expiresAt !== "string") return null;
  const expires = Date.parse(g.expiresAt);
  if (!g.ticket || !g.email || Number.isNaN(expires) || expires <= Date.now()) return null;
  return { ticket: g.ticket.slice(0, 200), email: g.email.slice(0, 255), expiresAt: g.expiresAt };
}

/** May Google ticket ang draft pero expired na (para sa mensaheng "Tap Continue with Google again") */
export function draftGoogleExpired(token: string): boolean {
  if (!token) return false;
  try {
    const raw = window.sessionStorage.getItem(keyFor(token));
    if (!raw) return false;
    const g = (JSON.parse(raw) as { google?: unknown }).google;
    return Boolean(g) && validGoogle(g) === null;
  } catch {
    return false;
  }
}

export function clearJoinDraft(token: string) {
  try {
    window.sessionStorage.removeItem(keyFor(token));
  } catch {
    // wala
  }
}
