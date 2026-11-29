/**
 * Draft ng registration form (Join): para hindi mawala ang tinype kapag nag-refresh, pinindot ang Back, o binuksan
 * ang Privacy Notice sa parehong tab. Nasa sessionStorage lang (nawawala kapag isinara ang tab), 30 minuto lang
 * mula sa huling pagbabago, at nabubura kapag naipasa, kapag sarado/expired ang link, at sa logout.
 * HINDI kailanman sine-save ang password, confirm password, o ang honeypot.
 */

export interface JoinDraft {
  studentNumber: string;
  lastname: string;
  firstname: string;
  middleInitial: string;
  year: string;
  gender: string;
  email: string;
  privacyAccepted: boolean;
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
    const empty = FIELDS.every((f) => !out[f]) && !out.privacyAccepted;
    return empty ? null : out;
  } catch {
    return null;
  }
}

/** Sine-save lang ang hindi sensitibong field; walang laman = binubura */
export function saveJoinDraft(token: string, form: JoinDraft) {
  if (!token) return;
  try {
    const data: Record<string, unknown> = { savedAt: Date.now(), privacyAccepted: form.privacyAccepted };
    for (const f of FIELDS) data[f] = form[f];
    const empty = FIELDS.every((f) => !form[f]) && !form.privacyAccepted;
    if (empty) window.sessionStorage.removeItem(keyFor(token));
    else window.sessionStorage.setItem(keyFor(token), JSON.stringify(data));
  } catch {
    // walang storage (private mode): gumagana pa rin ang form, walang draft lang
  }
}

export function clearJoinDraft(token: string) {
  try {
    window.sessionStorage.removeItem(keyFor(token));
  } catch {
    // wala
  }
}
