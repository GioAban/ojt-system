import { useCallback, useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { AlertTriangle, CheckCircle2, Link2Off, Loader2, MailWarning } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { hideUrlToken, readUrlToken } from "@/lib/urlToken";
import { logoutAndClear } from "@/offline/logout";
import { AuthShell, StatusBlock } from "@/components/auth/AuthShell";
import { Button } from "@/components/ui/button";

type Result = "changed" | "confirmed" | "expired" | "used" | "taken" | "invalid";
type Phase = "confirming" | "error" | Result;

/**
 * Link sa bagong email ng student (Profile → Change email). Kinukumpirma agad pagbukas (isang beses lang).
 * Pagkatapos: mag-log in ulit gamit ang bagong email (ang lumang login ay hindi na gumagana).
 */
export default function ConfirmEmail() {
  const navigate = useNavigate();
  const [token] = useState(readUrlToken);
  const [phase, setPhase] = useState<Phase>(token ? "confirming" : "invalid");
  const [email, setEmail] = useState("");
  const [error, setError] = useState("");
  const started = useRef(false);

  const run = useCallback(() => {
    setPhase("confirming");
    api
      .post<{ result: Result; email?: string }>("/public/email-change/confirm", { token })
      .then((res) => {
        setEmail(res.data.email ?? "");
        setPhase(res.data.result);
      })
      .catch((err) => {
        setError(getErrorMessage(err, "We couldn't reach the server. Check your connection and try again."));
        setPhase("error");
      });
  }, [token]);

  useEffect(() => {
    hideUrlToken();
    if (!token || started.current) return;
    started.current = true;
    run();
  }, [token, run]);

  async function toLogin() {
    // Binubura ang datos ng lumang login sa device na ito, saka mag-log in gamit ang bagong email
    if (localStorage.getItem("token")) await logoutAndClear();
    navigate("/login", { replace: true });
  }

  const login = (
    <Button size="lg" className="w-full" onClick={() => void toLogin()}>
      Log in
    </Button>
  );

  return (
    <AuthShell label="Email change">
      {phase === "confirming" && (
        <StatusBlock icon={<Loader2 className="h-7 w-7 animate-spin" />} title="Confirming your new email...">
          <p>This only takes a moment.</p>
        </StatusBlock>
      )}
      {phase === "error" && (
        <StatusBlock icon={<AlertTriangle className="h-7 w-7" />} tone="warning" title="Something went wrong">
          <p>{error}</p>
          <Button size="lg" className="w-full" onClick={run}>Try again</Button>
        </StatusBlock>
      )}
      {phase === "changed" && (
        <StatusBlock icon={<CheckCircle2 className="h-7 w-7" />} tone="success" title="Your email was changed">
          <p>
            Your account now uses <span className="break-all font-medium text-foreground">{email}</span>. Log in again with
            your new email or your Student ID.
          </p>
          {login}
        </StatusBlock>
      )}
      {phase === "confirmed" && (
        <StatusBlock icon={<CheckCircle2 className="h-7 w-7" />} tone="success" title="Your email is confirmed">
          <p>
            <span className="break-all font-medium text-foreground">{email}</span> is confirmed. You can now use Forgot
            password with it.
          </p>
          <Button size="lg" className="w-full" onClick={() => navigate(localStorage.getItem("token") ? "/profile" : "/login", { replace: true })}>
            Continue
          </Button>
        </StatusBlock>
      )}
      {phase === "taken" && (
        <StatusBlock icon={<MailWarning className="h-7 w-7" />} tone="warning" title="That email is already in use">
          <p>Another account started using this email, so we couldn't change yours. Your old email still works.</p>
          {login}
        </StatusBlock>
      )}
      {(phase === "expired" || phase === "used" || phase === "invalid") && (
        <StatusBlock icon={<Link2Off className="h-7 w-7" />} tone="warning"
          title={phase === "expired" ? "This link has expired" : phase === "used" ? "This link was already used" : "This link isn't valid"}>
          <p>Your email wasn't changed. You can ask for a new link in your Profile.</p>
          {login}
        </StatusBlock>
      )}
    </AuthShell>
  );
}
