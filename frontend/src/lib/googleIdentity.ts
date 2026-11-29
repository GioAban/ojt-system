/**
 * Google Identity Services (GIS): ang opisyal na "Sign in with Google" button. Ang script ay kinukuha lang
 * kapag kailangan (registration at login page), isang beses, at may 8 segundong limit. Kapag hindi makuha
 * (offline, naharang, mabagal), null ang sagot at walang ipinapakitang button; ang karaniwang form ang gamit.
 * Ang button mismo ay galing sa Google (tamang logo, kulay at salita), kaya hindi namin ito ginagaya.
 */

const SRC = "https://accounts.google.com/gsi/client";
const TIMEOUT_MS = 8000;

export interface GsiButtonOptions {
  type: "standard";
  theme: "outline" | "filled_blue" | "filled_black";
  size: "large";
  text: "continue_with" | "signin_with";
  shape: "rectangular";
  logo_alignment: "left";
  width: number;
  /** Wika ng button; "en" para tugma sa ibang bahagi ng page (hindi sa wika ng browser) */
  locale: string;
}

interface GsiInitOptions {
  client_id: string;
  callback: (response: { credential?: string }) => void;
  nonce: string;
  ux_mode: "popup";
  auto_select: boolean;
  itp_support: boolean;
  use_fedcm_for_button: boolean;
  cancel_on_tap_outside: boolean;
}

interface GsiId {
  initialize(options: GsiInitOptions): void;
  renderButton(parent: HTMLElement, options: GsiButtonOptions): void;
  disableAutoSelect(): void;
}

declare global {
  interface Window {
    google?: { accounts?: { id?: GsiId } };
  }
}

let loading: Promise<GsiId | null> | null = null;

export function loadGoogleIdentity(): Promise<GsiId | null> {
  if (window.google?.accounts?.id) return Promise.resolve(window.google.accounts.id);
  if (!loading) {
    loading = new Promise<GsiId | null>((resolve) => {
      const done = (value: GsiId | null) => {
        window.clearTimeout(timer);
        resolve(value);
      };
      const timer = window.setTimeout(() => done(null), TIMEOUT_MS);
      let script = document.querySelector<HTMLScriptElement>(`script[src="${SRC}"]`);
      if (!script) {
        script = document.createElement("script");
        script.src = SRC;
        script.async = true;
        script.defer = true;
        document.head.appendChild(script);
      }
      script.addEventListener("load", () => done(window.google?.accounts?.id ?? null));
      script.addEventListener("error", () => done(null));
    }).then((id) => {
      // Hindi tinatandaan ang pagkabigo: susubukan ulit sa susunod na pagbukas ng page
      if (!id) {
        loading = null;
        document.querySelector(`script[src="${SRC}"]`)?.remove();
      }
      return id;
    });
  }
  return loading;
}

/**
 * Inilalagay ang button sa `parent`. Ang `onCredential` ay tinatawag na may ID token (ipapasa sa server kasama
 * ang parehong nonce). Bawat pindot ay kailangan ng bagong nonce, kaya tinatawag ulit ito pagkatapos.
 */
export function renderGoogleButton(
  gsi: GsiId,
  parent: HTMLElement,
  options: { clientId: string; nonce: string; text: GsiButtonOptions["text"]; theme: GsiButtonOptions["theme"]; width: number },
  onCredential: (credential: string) => void,
) {
  gsi.initialize({
    client_id: options.clientId,
    callback: (response) => {
      if (response.credential) onCredential(response.credential);
    },
    nonce: options.nonce,
    ux_mode: "popup",
    auto_select: false,
    itp_support: true,
    use_fedcm_for_button: true,
    cancel_on_tap_outside: true,
  });
  parent.replaceChildren();
  gsi.renderButton(parent, {
    type: "standard",
    theme: options.theme,
    size: "large",
    text: options.text,
    shape: "rectangular",
    logo_alignment: "left",
    width: Math.round(Math.max(200, Math.min(400, options.width))),
    locale: "en",
  });
}
