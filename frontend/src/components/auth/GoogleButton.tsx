import { useEffect, useRef, useState } from "react";
import { Loader2 } from "lucide-react";
import api from "@/lib/api";
import { getClientConfig } from "@/lib/clientConfig";
import { loadGoogleIdentity, renderGoogleButton } from "@/lib/googleIdentity";
import { isInAppBrowser } from "@/lib/inAppBrowser";
import { InAppBrowserHint } from "@/components/auth/InAppBrowserHint";

type State = "loading" | "ready" | "hidden" | "inapp";

interface Props {
  purpose: "register" | "signin";
  /** Ang ID token at ang nonce nito; mag-throw ng Error na may mensahe kapag hindi tinanggap ng server */
  onCredential: (credential: string, nonce: string) => Promise<void>;
  /** Maikling linya sa ilalim ng button (hal. "For students") */
  caption?: string;
}

type Prepared =
  | { kind: "hidden" }
  | { kind: "inapp" }
  | { kind: "ready"; gsi: NonNullable<Awaited<ReturnType<typeof loadGoogleIdentity>>>; clientId: string; nonce: string };

/** Lahat ng kailangan bago ipakita ang button; "hidden" sa anumang problema (walang sirang makikita) */
async function prepare(): Promise<Prepared> {
  const config = await getClientConfig();
  if (!config.googleClientId) return { kind: "hidden" };
  if (isInAppBrowser()) return { kind: "inapp" };
  const gsi = await loadGoogleIdentity();
  if (!gsi) return { kind: "hidden" };
  try {
    const nonce = (await api.get<{ nonce: string }>("/auth/google/nonce")).data.nonce;
    return nonce ? { kind: "ready", gsi, clientId: config.googleClientId, nonce } : { kind: "hidden" };
  } catch {
    return { kind: "hidden" };
  }
}

/**
 * Opisyal na Google button (galing sa Google Identity Services). Walang ipinapakita kapag naka-off sa server,
 * offline, o hindi makuha ang script; ang karaniwang form ang gagamitin. Sa in-app browser: paalala lang.
 * Kasama ang "or" na guhit, kaya walang naiiwang guhit kapag walang button.
 */
export function GoogleButton({ purpose, onCredential, caption }: Props) {
  const [state, setState] = useState<State>("loading");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  // Bawat pindot ay kailangan ng bagong nonce, kaya bagong button pagkatapos ng bawat subok
  const [round, setRound] = useState(0);
  const box = useRef<HTMLDivElement>(null);
  const handler = useRef(onCredential);

  useEffect(() => {
    handler.current = onCredential;
  }, [onCredential]);

  // Kapag pinalitan ang light/dark, bagong button na may tamang kulay
  useEffect(() => {
    const root = document.documentElement;
    let dark = root.classList.contains("dark");
    const observer = new MutationObserver(() => {
      const now = root.classList.contains("dark");
      if (now !== dark) {
        dark = now;
        setRound((n) => n + 1);
      }
    });
    observer.observe(root, { attributes: true, attributeFilter: ["class"] });
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    let stop = false;
    prepare().then((p) => {
      if (stop) return;
      if (p.kind !== "ready") return setState(p.kind);
      const el = box.current;
      if (!el) return setState("hidden");
      const dark = document.documentElement.classList.contains("dark");
      renderGoogleButton(
        p.gsi,
        el,
        {
          clientId: p.clientId,
          nonce: p.nonce,
          text: purpose === "register" ? "continue_with" : "signin_with",
          theme: dark ? "filled_black" : "outline",
          width: el.parentElement?.clientWidth ?? 320,
        },
        async (credential) => {
          setError("");
          setBusy(true);
          try {
            await handler.current(credential, p.nonce);
          } catch (err) {
            setError(err instanceof Error && err.message ? err.message : "Google sign-in didn't work. Please try again.");
          } finally {
            setBusy(false);
            setRound((n) => n + 1);
          }
        },
      );
      setState("ready");
    });
    return () => {
      stop = true;
    };
  }, [purpose, round]);

  if (state === "hidden") return null;

  return (
    <div className="flex flex-col gap-3">
      {state === "inapp" ? (
        <InAppBrowserHint purpose={purpose} />
      ) : (
        <div className="flex flex-col items-center gap-2">
          <div className="relative flex min-h-11 w-full max-w-[400px] items-center justify-center">
            {state === "loading" && (
              <div aria-hidden="true" className="h-10 w-full animate-pulse rounded-md border bg-muted" />
            )}
            <div
              ref={box}
              className={state === "loading" ? "absolute inset-0 opacity-0" : "flex w-full justify-center"}
              aria-busy={busy}
            />
            {busy && (
              <div className="absolute inset-0 flex items-center justify-center gap-2 rounded-md bg-background/85 text-sm">
                <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" /> Checking with Google...
              </div>
            )}
          </div>
          {caption && state === "ready" && <p className="text-center text-xs text-muted-foreground">{caption}</p>}
          {error && (
            <p role="alert" className="w-full rounded-md bg-destructive/10 px-3 py-2 text-sm text-destructive">
              {error}
            </p>
          )}
        </div>
      )}
      <div className="flex items-center gap-3 text-xs uppercase tracking-wide text-muted-foreground" aria-hidden="true">
        <span className="h-px flex-1 bg-border" />
        or
        <span className="h-px flex-1 bg-border" />
      </div>
    </div>
  );
}
