/**
 * Batch 16: ang setup token na galing sa login (pansamantalang password). Nasa sessionStorage lang (nawawala kapag
 * isinara ang tab) at hindi kailanman nasa localStorage: hindi ito session at hindi ito dapat maiwan sa device.
 */
export interface SetupSession {
  token: string;
  firstName: string;
  /** "This is a shared computer" na pinili sa login */
  shared: boolean;
}

const KEY = "ojt-setup-session";

export function saveSetupSession(s: SetupSession) {
  try {
    sessionStorage.setItem(KEY, JSON.stringify(s));
  } catch {
    // walang storage: gagana pa rin habang bukas ang page (state ng Login)
  }
}

export function loadSetupSession(): SetupSession | null {
  try {
    const raw = sessionStorage.getItem(KEY);
    if (!raw) return null;
    const v = JSON.parse(raw) as Partial<SetupSession>;
    return typeof v.token === "string" && v.token
      ? { token: v.token, firstName: typeof v.firstName === "string" ? v.firstName : "", shared: v.shared === true }
      : null;
  } catch {
    return null;
  }
}

export function clearSetupSession() {
  try {
    sessionStorage.removeItem(KEY);
  } catch {
    // wala
  }
}
