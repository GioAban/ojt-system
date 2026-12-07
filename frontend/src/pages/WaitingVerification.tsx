import { useCallback, useEffect, useMemo, useState, type FormEvent } from "react";
import { Link, Navigate, useNavigate } from "react-router-dom";
import axios from "axios";
import { Hourglass, MailCheck, RotateCw, TriangleAlert } from "lucide-react";
import { API_BASE } from "@/lib/apiBase";
import { getErrorMessage } from "@/lib/errors";
import { cn } from "@/lib/utils";
import { useCooldown } from "@/hooks/useCooldown";
import { clearWaitingSession, loadWaitingSession, saveWaitingSession } from "@/lib/waitingSession";
import { resendSecondsLeft, type WaitingInfo } from "@/lib/verification";
import { AuthShell } from "@/components/auth/AuthShell";
import { FormField } from "@/components/forms/FormField";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";

/** Hiwalay na client: walang session na idinadagdag at walang offline cache (waiting token lang) */
const waitingApi = axios.create({ baseURL: API_BASE });

interface Sent {
  email: string;
  linkSent: boolean;
  linkSentAt: string | null;
  nextResendAt: string | null;
}

/**
 * Batch 22: tapos na ang setup pero hindi pa verified. Email mode: "Check your email" (Resend, palitan ang email,
 * puwede ring i-verify ng coordinator). Manual mode: "Waiting for your coordinator" (walang ipinapangakong email).
 * Ang mode ay laging galing sa server (ang kasalukuyang setting ng coordinator).
 */
export default function WaitingVerification() {
  const navigate = useNavigate();
  const session = useMemo(() => loadWaitingSession(), []);
  const [info, setInfo] = useState<WaitingInfo | null>(null);
  const [ended, setEnded] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  const [sending, setSending] = useState(false);
  const [changing, setChanging] = useState(false);
  const [newEmail, setNewEmail] = useState("");
  const [emailError, setEmailError] = useState("");
  const cooldown = useCooldown(0);
  const { start } = cooldown;

  const auth = useMemo(() => ({ headers: { Authorization: `Bearer ${session?.token ?? ""}` } }), [session]);

  const signOut = useCallback(() => {
    clearWaitingSession();
    navigate("/login", { replace: true });
  }, [navigate]);

  const handleError = useCallback((err: unknown, fallback: string) => {
    if (axios.isAxiosError(err) && err.response?.status === 401) {
      clearWaitingSession();
      setEnded(true);
      return "";
    }
    return getErrorMessage(err, fallback);
  }, []);

  const load = useCallback(() => {
    waitingApi
      .get<WaitingInfo>("/auth/student/waiting", auth)
      .then((res) => {
        setInfo(res.data);
        start(resendSecondsLeft(res.data.nextResendAt));
      })
      .catch((err) => setLoadError(handleError(err, "Couldn't load this page. Check your connection and try again.")));
  }, [auth, handleError, start]);

  useEffect(() => {
    if (session) load();
  }, [session, load]);

  if (!session && !ended) return <Navigate to="/login" replace />;

  async function resend() {
    setSending(true);
    setError("");
    setNote("");
    try {
      const res = await waitingApi.post<Sent>("/auth/student/waiting/resend", null, auth);
      setInfo((i) => (i ? { ...i, linkSentAt: res.data.linkSentAt, linkProblem: null } : i));
      start(resendSecondsLeft(res.data.nextResendAt) || 60);
      setNote("We sent a new link. Only the newest link works.");
    } catch (err) {
      setError(handleError(err, "Couldn't send the link. Try again."));
    } finally {
      setSending(false);
    }
  }

  async function changeEmail(e: FormEvent) {
    e.preventDefault();
    const typed = newEmail.trim();
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(typed)) {
      setEmailError("Email doesn't look right (example: juan@gmail.com).");
      return;
    }
    setSending(true);
    setEmailError("");
    setNote("");
    setError("");
    try {
      const res = await waitingApi.post<Sent>("/auth/student/waiting/email", { email: typed }, auth);
      setInfo((i) => (i ? { ...i, email: res.data.email, linkSentAt: res.data.linkSentAt, linkProblem: null } : i));
      if (session) saveWaitingSession({ ...session, email: res.data.email });
      setChanging(false);
      setNewEmail("");
      if (res.data.linkSent) start(resendSecondsLeft(res.data.nextResendAt) || 60);
      setNote(res.data.linkSent ? `Saved. We sent a new link to ${res.data.email}.` : `Saved. Your email is now ${res.data.email}.`);
    } catch (err) {
      setEmailError(handleError(err, "Couldn't change your email. Try again."));
    } finally {
      setSending(false);
    }
  }

  if (ended) {
    return (
      <AuthShell label="Account">
        <div className="flex flex-col items-center gap-3 py-2 text-center">
          <h1 className="text-lg font-semibold">Please sign in again</h1>
          <p className="text-sm text-muted-foreground">
            This page closed. Sign in with your Student ID and the password you chose to see where your account is.
          </p>
          <Link to="/login" className="mt-1 w-full">
            <Button className="w-full" size="lg">Go to sign in</Button>
          </Link>
        </div>
      </AuthShell>
    );
  }

  if (!info) {
    return (
      <AuthShell label="Account">
        {loadError ? (
          <div className="flex flex-col gap-3 text-sm">
            <p role="alert" className="text-destructive">{loadError}</p>
            <Button onClick={() => { setLoadError(""); load(); }}>Try again</Button>
          </div>
        ) : (
          <p className="text-sm text-muted-foreground">Opening…</p>
        )}
      </AuthShell>
    );
  }

  const coordinator = info.coordinatorName ? `Your coordinator (${info.coordinatorName})` : "Your coordinator";

  if (info.mode === "MANUAL") {
    return (
      <AuthShell label="Account">
        <div className="flex flex-col gap-4" role="status" aria-live="polite">
          <div className="flex flex-col items-center gap-2 text-center">
            <div className="rounded-full bg-amber-500/15 p-3 text-amber-700 dark:text-amber-300">
              <Hourglass className="h-7 w-7" aria-hidden />
            </div>
            <h1 className="text-lg font-semibold">Waiting for your coordinator</h1>
            <p className="text-sm text-muted-foreground">
              You finished setting up your account, {info.firstName}. {coordinator} will verify it. You can sign in once
              they do.
            </p>
          </div>
          <div className="rounded-lg bg-muted/50 px-4 py-3 text-sm">
            <p className="font-medium">What to do now</p>
            <p className="text-muted-foreground">
              Sign in again later with your Student ID and the password you just chose.
            </p>
            <p className="mt-2 font-medium">Taking more than 2 days?</p>
            <p className="text-muted-foreground">Message your coordinator or visit the OJT office.</p>
          </div>
          <p className="text-xs text-muted-foreground">
            Forgot the password you just chose? Ask your coordinator to reset it.
          </p>
          <Button variant="outline" size="lg" className="w-full" onClick={signOut}>Sign out</Button>
        </div>
      </AuthShell>
    );
  }

  const notSent = info.linkProblem === "NOT_SENT";
  return (
    <AuthShell label="Account">
      <div className="flex flex-col gap-4">
        <div className="flex flex-col items-center gap-2 text-center" role="status" aria-live="polite">
          <div className={cn("rounded-full p-3", notSent ? "bg-destructive/10 text-destructive" : "bg-primary/10 text-primary")}>
            {notSent ? <TriangleAlert className="h-7 w-7" aria-hidden /> : <MailCheck className="h-7 w-7" aria-hidden />}
          </div>
          <h1 className="text-lg font-semibold">Check your email</h1>
          {notSent ? (
            <p className="text-sm text-muted-foreground">
              We couldn't send the email to <span className="break-all font-medium text-foreground">{info.email}</span>.
              Check the address, or ask your coordinator to verify you.
            </p>
          ) : (
            <p className="text-sm text-muted-foreground">
              We sent a link to <span className="break-all font-medium text-foreground">{info.email}</span>. Open it to
              verify your account. It works for 48 hours.
            </p>
          )}
        </div>

        {info.sandboxNote && (
          <p className="rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-sm">
            Email may be slow or not arrive right now. Your coordinator can verify you.
          </p>
        )}

        {note && <p className="text-sm text-muted-foreground" role="status">{note}</p>}
        {error && <p role="alert" className="rounded-lg bg-destructive/10 p-3 text-sm text-destructive">{error}</p>}

        <Button type="button" size="lg" className="w-full" disabled={sending || cooldown.left > 0} onClick={() => void resend()}>
          <RotateCw className={cn("h-4 w-4", sending && "animate-spin")} aria-hidden />
          {sending ? "Sending…" : "Send a new link"}
        </Button>
        {cooldown.left > 0 && (
          <p className="-mt-2 text-center text-xs text-muted-foreground">Available in {cooldown.left} s</p>
        )}

        {changing ? (
          <form onSubmit={changeEmail} noValidate className="flex flex-col gap-2 rounded-lg border p-3">
            <FormField id="waiting-email" label="Your email" required error={emailError}
              hint="We'll send a new link there. The old link stops working.">
              <Input id="waiting-email" type="email" inputMode="email" autoComplete="email" maxLength={255}
                value={newEmail} onChange={(e) => { setNewEmail(e.target.value); setEmailError(""); }} autoFocus
                aria-invalid={emailError ? true : undefined} />
            </FormField>
            <div className="flex flex-col gap-2 sm:flex-row-reverse">
              <Button type="submit" disabled={sending}>Send link</Button>
              <Button type="button" variant="ghost" onClick={() => { setChanging(false); setEmailError(""); }}>Cancel</Button>
            </div>
          </form>
        ) : (
          <button type="button" className="text-sm text-primary underline underline-offset-2" onClick={() => setChanging(true)}>
            Wrong email? Change it
          </button>
        )}

        <div className="border-t pt-3 text-sm text-muted-foreground">
          <p>Didn't get it? Check your Spam or Promotions folder.</p>
          <p>{coordinator} can also verify you.</p>
          <p className="mt-2 text-xs">Forgot the password you just chose? Ask your coordinator to reset it.</p>
        </div>
        <Button variant="outline" size="lg" className="w-full" onClick={signOut}>Sign out</Button>
      </div>
    </AuthShell>
  );
}
