import { useEffect, useMemo, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import axios from "axios";
import { CircleCheck, CircleX, ShieldQuestion } from "lucide-react";
import { API_BASE } from "@/lib/apiBase";
import { getErrorMessage } from "@/lib/errors";
import { linkStateText, type LinkState } from "@/lib/verification";
import { clearWaitingSession } from "@/lib/waitingSession";
import { AuthShell } from "@/components/auth/AuthShell";
import { Button } from "@/components/ui/button";

const publicApi = axios.create({ baseURL: API_BASE });

/**
 * Batch 22: ang link sa email ("Verify your OJT account"). Walang login; gumagana sa kahit anong phone o computer.
 * Ang pagbukas ng page ay hindi gumagamit ng link (ligtas sa mga link scanner): ang pindot lang ang nagve-verify.
 */
export default function VerifyAccount() {
  const [params] = useSearchParams();
  const token = useMemo(() => params.get("token") ?? "", [params]);
  // Walang token sa link = hindi gumagana (walang tanong sa server)
  const [state, setState] = useState<LinkState | null>(() => (token ? null : "INVALID"));
  const [who, setWho] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    if (!token) return;
    let cancelled = false;
    publicApi
      .post<{ state: LinkState; firstName: string | null; lastInitial: string | null }>("/public/account-verify/check", { token })
      .then((res) => {
        if (cancelled) return;
        setState(res.data.state);
        setWho([res.data.firstName, res.data.lastInitial].filter(Boolean).join(" "));
      })
      .catch((err) => {
        if (!cancelled) setError(getErrorMessage(err, "Couldn't open this link. Check your connection and try again."));
      });
    return () => {
      cancelled = true;
    };
  }, [token]);

  async function act(kind: "confirm" | "not-me") {
    setBusy(true);
    setError("");
    try {
      const res = await publicApi.post<{ result: LinkState }>(`/public/account-verify/${kind}`, { token });
      setState(res.data.result);
      // Ang waiting page sa device na ito (kung meron) ay luma na
      if (res.data.result === "VERIFIED") clearWaitingSession();
    } catch (err) {
      setError(getErrorMessage(err, "Couldn't do that. Check your connection and try again."));
    } finally {
      setBusy(false);
    }
  }

  if (state === null) {
    return (
      <AuthShell label="Verify your account">
        {error ? <p role="alert" className="text-sm text-destructive">{error}</p>
          : <p className="text-sm text-muted-foreground">Checking your link…</p>}
      </AuthShell>
    );
  }

  if (state === "VALID") {
    return (
      <AuthShell label="Verify your account">
        <div className="flex flex-col gap-4">
          <div className="flex flex-col items-center gap-2 text-center">
            <div className="rounded-full bg-primary/10 p-3 text-primary">
              <ShieldQuestion className="h-7 w-7" aria-hidden />
            </div>
            <h1 className="text-lg font-semibold">Verify your account</h1>
            <p className="text-sm text-muted-foreground">
              This link is for <span className="font-medium text-foreground">{who || "a student"}</span> (OJT System).
            </p>
          </div>
          {error && <p role="alert" className="rounded-lg bg-destructive/10 p-3 text-sm text-destructive">{error}</p>}
          <Button size="lg" className="w-full" disabled={busy} onClick={() => void act("confirm")}>
            {busy ? "Verifying…" : "Verify my account"}
          </Button>
          <button type="button" disabled={busy} onClick={() => void act("not-me")}
            className="text-sm text-muted-foreground underline underline-offset-2 hover:text-foreground">
            This isn't me
          </button>
        </div>
      </AuthShell>
    );
  }

  const t = linkStateText(state);
  const good = state === "VERIFIED" || state === "ALREADY_VERIFIED" || state === "REPORTED";
  return (
    <AuthShell label="Verify your account">
      <div className="flex flex-col items-center gap-3 py-2 text-center" role="status" aria-live="polite">
        <div className={good ? "rounded-full bg-emerald-500/15 p-3 text-emerald-700 dark:text-emerald-300"
          : "rounded-full bg-muted p-3 text-muted-foreground"}>
          {good ? <CircleCheck className="h-7 w-7" aria-hidden /> : <CircleX className="h-7 w-7" aria-hidden />}
        </div>
        <h1 className="text-lg font-semibold">{t.title}</h1>
        <p className="text-sm text-muted-foreground">{t.text}</p>
        {t.signIn && (
          <Link to="/login" className="mt-1 w-full">
            <Button className="w-full" size="lg">{state === "VERIFIED" || state === "ALREADY_VERIFIED" ? "Sign in" : "Go to sign in"}</Button>
          </Link>
        )}
      </div>
    </AuthShell>
  );
}
