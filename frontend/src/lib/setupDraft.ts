/**
 * Batch 16: draft ng setup page (email, contact, at ang tsek ng privacy) para walang mawala kapag nag-refresh, o kapag
 * isinara at binuksan ulit ng in-app browser ang tab. sessionStorage lang, 30 minuto mula sa huling pagbabago, at
 * nabubura kapag natapos, kapag nag-sign out, o kapag hindi na tinanggap ang setup token.
 * HINDI KAILANMAN sine-save ang password o ang confirm password.
 */
export interface SetupDraft {
  email: string;
  contact: string;
  privacyAccepted: boolean;
}

const PREFIX = "ojt-setup-draft:";
export const SETUP_DRAFT_MINUTES = 30;

/** Maikling hash (FNV-1a) ng Student ID, para hindi ang mismong ID ang nasa key */
function keyFor(owner: string) {
  let h = 0x811c9dc5;
  const v = owner.trim().toLowerCase();
  for (let i = 0; i < v.length; i++) {
    h ^= v.charCodeAt(i);
    h = Math.imul(h, 0x01000193) >>> 0;
  }
  return PREFIX + h.toString(16).padStart(8, "0");
}

export function loadSetupDraft(owner: string, now = Date.now()): SetupDraft | null {
  if (!owner) return null;
  try {
    const raw = window.sessionStorage.getItem(keyFor(owner));
    if (!raw) return null;
    const p = JSON.parse(raw) as Partial<SetupDraft> & { savedAt?: number };
    if (!p.savedAt || now - p.savedAt > SETUP_DRAFT_MINUTES * 60_000) {
      window.sessionStorage.removeItem(keyFor(owner));
      return null;
    }
    const out: SetupDraft = {
      email: typeof p.email === "string" ? p.email.slice(0, 255) : "",
      contact: typeof p.contact === "string" ? p.contact.slice(0, 1300) : "",
      privacyAccepted: p.privacyAccepted === true,
    };
    return out.email || out.contact || out.privacyAccepted ? out : null;
  } catch {
    return null;
  }
}

/** Ang tatlong field lang ang isinusulat, kahit may iba pang laman ang ipinasang object */
export function saveSetupDraft(owner: string, draft: SetupDraft, now = Date.now()) {
  if (!owner) return;
  try {
    const data = { email: draft.email, contact: draft.contact, privacyAccepted: draft.privacyAccepted, savedAt: now };
    if (!data.email && !data.contact && !data.privacyAccepted) window.sessionStorage.removeItem(keyFor(owner));
    else window.sessionStorage.setItem(keyFor(owner), JSON.stringify(data));
  } catch {
    // walang storage (private mode): gumagana pa rin ang form, walang draft lang
  }
}

export function clearSetupDraft(owner: string) {
  if (!owner) return;
  try {
    window.sessionStorage.removeItem(keyFor(owner));
  } catch {
    // wala
  }
}
