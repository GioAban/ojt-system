import { CONTACT_SEPARATOR, CONTACT_SETUP_MAX, checkContacts, joinContacts } from "@/lib/contactNumbers";
import { ContactNumbersEditor } from "@/components/students/ContactNumbersEditor";
import { useEffect, useMemo, useState, type FormEvent } from "react";
import { Link, Navigate, useNavigate } from "react-router-dom";
import axios from "axios";
import { CheckCircle2, Eye, EyeOff, LogIn, ShieldCheck, WifiOff } from "lucide-react";
import { API_BASE } from "@/lib/apiBase";
import { getErrorMessage, getFieldErrors } from "@/lib/errors";
import { startSession, type AuthData } from "@/lib/authSession";
import { markPasswordOk, markProfileOk } from "@/lib/studentSession";
import { markPrivacyOk } from "@/lib/privacy";
import { clearSetupSession, loadSetupSession } from "@/lib/setupSession";
import { isWaitingResponse, type WaitingResponse } from "@/lib/verification";
import { saveWaitingSession } from "@/lib/waitingSession";
import { clearSetupDraft, loadSetupDraft, saveSetupDraft, SETUP_DRAFT_MINUTES } from "@/lib/setupDraft";
import { passwordStrength } from "@/lib/passwordStrength";
import { useConnection } from "@/offline/connection";
import { AuthShell } from "@/components/auth/AuthShell";
import { FormField } from "@/components/forms/FormField";
import { PrivacySheet } from "@/components/privacy/PrivacySheet";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { RequiredMark } from "@/components/ui/label";
import { cn } from "@/lib/utils";

interface SetupInfo {
  firstName: string;
  lastName: string;
  studentNumber: string;
  kind: "IMPORTED" | "TEMPORARY";
  email: string | null;
  contact: string | null;
  needs: { email: boolean; contact: boolean; privacy: boolean };
  /** Batch 16: ang mga numerong nasa listahan na (hal. mula sa import) */
  contacts?: string[];
  privacyVersion: string;
  coordinatorName: string | null;
  /** Batch 22: EMAIL o MANUAL kapag may verification pagkatapos ng setup */
  verifyAfter?: "EMAIL" | "MANUAL" | null;
}

interface Form {
  newPassword: string;
  confirmPassword: string;
  email: string;
  /** Batch 16: mga numero sa iisang linya ("a / b"); opsyonal, hanggang 3 */
  contact: string;
  privacyAccepted: boolean;
}

function boxes(line: string) {
  return line ? line.split(CONTACT_SEPARATOR) : [];
}

/** Hanggang 3 dito, o kung ilan ang galing na sa listahan ng coordinator */
function setupMax(info: SetupInfo) {
  return Math.max(CONTACT_SETUP_MAX, (info.contacts ?? []).length);
}

type Errors = Partial<Record<keyof Form, string>>;

/** Hiwalay na client: walang session na idinadagdag at walang offline cache (setup token lang) */
const setupApi = axios.create({ baseURL: API_BASE });

function validate(f: Form, info: SetupInfo): Errors {
  const e: Errors = {};
  if (f.newPassword.length < 8) e.newPassword = "Password must be at least 8 characters.";
  else if (new TextEncoder().encode(f.newPassword).length > 72) e.newPassword = "Password is too long (max 72 characters).";
  else if (f.newPassword.trim().toLowerCase() === info.studentNumber.trim().toLowerCase())
    e.newPassword = "Don't use your Student ID as your password.";
  if (!e.newPassword && f.confirmPassword !== f.newPassword) e.confirmPassword = "Passwords don't match.";
  if (info.needs.email) {
    if (!f.email.trim()) e.email = "Enter your email.";
    else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(f.email.trim())) e.email = "Email doesn't look right (example: juan@gmail.com).";
  }
  if (info.needs.contact) {
    const c = checkContacts(boxes(f.contact), setupMax(info));
    const problem = c.tooMany ?? Object.values(c.errors)[0];
    if (problem) e.contact = problem;
  }
  if (info.needs.privacy && !f.privacyAccepted) e.privacyAccepted = "Please read and accept the Data Privacy Notice.";
  return e;
}

/**
 * Batch 16: unang sign in ng student na may pansamantalang password (na-import, o ni-reset ng coordinator).
 * Isang page: bagong password, email at contact (kung kailangan), at ang Privacy Notice. Walang approval: pagkatapos
 * ay normal na session at Home. Ang Privacy Notice ay nasa sheet sa parehong page (walang nawawala), at ang email,
 * contact at tsek ay may draft sa tab na ito; ang password ay nasa memory lang.
 */
export default function AccountSetup() {
  const navigate = useNavigate();
  const session = useMemo(() => loadSetupSession(), []);
  const { online } = useConnection();

  const [info, setInfo] = useState<SetupInfo | null>(null);
  const [ended, setEnded] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [form, setForm] = useState<Form>({ newPassword: "", confirmPassword: "", email: "", contact: "", privacyAccepted: false });
  const [restored, setRestored] = useState(false);
  const [errors, setErrors] = useState<Errors>({});
  const [formError, setFormError] = useState("");
  const [saving, setSaving] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [privacyOpen, setPrivacyOpen] = useState(false);
  const [attempt, setAttempt] = useState(0);

  const auth = useMemo(() => ({ headers: { Authorization: `Bearer ${session?.token ?? ""}` } }), [session]);

  function endSession() {
    if (info) clearSetupDraft(info.studentNumber);
    clearSetupSession();
    setEnded(true);
  }

  useEffect(() => {
    if (!session) return;
    let cancelled = false;
    setLoadError("");
    setupApi
      .get<SetupInfo>("/auth/student/setup", auth)
      .then((res) => {
        if (cancelled) return;
        const i = res.data;
        setInfo(i);
        const draft = loadSetupDraft(i.studentNumber);
        setForm((f) => ({
          ...f,
          email: draft?.email || i.email || "",
          contact: draft?.contact || joinContacts(i.contacts ?? (i.contact ? [i.contact] : [])) || "",
          privacyAccepted: draft?.privacyAccepted ?? false,
        }));
        setRestored(Boolean(draft));
      })
      .catch((err) => {
        if (cancelled) return;
        if (axios.isAxiosError(err) && err.response?.status === 401) {
          clearSetupSession();
          setEnded(true);
        } else {
          setLoadError(getErrorMessage(err, "Couldn't open the setup. Check your connection and try again."));
        }
      });
    return () => {
      cancelled = true;
    };
  }, [session, auth, attempt]);

  // Draft habang nagta-type (walang password)
  useEffect(() => {
    if (info) saveSetupDraft(info.studentNumber, { email: form.email, contact: form.contact, privacyAccepted: form.privacyAccepted });
  }, [info, form.email, form.contact, form.privacyAccepted]);

  if (!session && !ended) return <Navigate to="/login" replace />;

  function set<K extends keyof Form>(key: K, value: Form[K]) {
    setForm((f) => ({ ...f, [key]: value }));
    setErrors((e) => ({ ...e, [key]: undefined }));
  }

  const describe = (key: keyof Form) =>
    errors[key] ? { "aria-invalid": true as const, "aria-describedby": `setup-${key}-error` } : {};

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (!info || saving) return;
    setFormError("");
    const found = validate(form, info);
    setErrors(found);
    if (Object.keys(found).length > 0) {
      document.getElementById(`setup-${Object.keys(found)[0]}`)?.focus();
      return;
    }
    setSaving(true);
    try {
      const res = await setupApi.post<AuthData | WaitingResponse>("/auth/student/setup", {
        newPassword: form.newPassword,
        confirmPassword: form.confirmPassword,
        email: info.needs.email ? form.email.trim() : null,
        contacts: info.needs.contact ? checkContacts(boxes(form.contact), setupMax(info)).values : null,
        privacyAccepted: info.needs.privacy ? form.privacyAccepted : null,
        privacyVersion: info.privacyVersion,
      }, auth);
      clearSetupDraft(info.studentNumber);
      clearSetupSession();
      // Batch 22: na-import: walang session pa; naghihintay ng link (Email) o ng coordinator (Manual)
      if (isWaitingResponse(res.data)) {
        const d = res.data;
        saveWaitingSession({ token: d.waitingToken, mode: d.mode, email: d.email, firstName: d.firstName ?? "", linkSent: d.linkSent === true });
        navigate("/waiting", { replace: true });
        return;
      }
      startSession(res.data, session?.shared ?? false);
      markPasswordOk();
      markPrivacyOk();
      markProfileOk();
      navigate("/student/home", { replace: true, state: { setupDone: true } });
    } catch (err) {
      if (axios.isAxiosError(err)) {
        const status = err.response?.status;
        if (status === 401) {
          endSession();
          return;
        }
        const fields = getFieldErrors(err) as Errors;
        if (Object.keys(fields).length > 0) {
          setErrors(fields);
          return;
        }
        if (status === 409) {
          setErrors((x) => ({ ...x, email: getErrorMessage(err, "This email is already used by another account.") }));
          document.getElementById("setup-email")?.focus();
          return;
        }
        if (!err.response) {
          setFormError("Couldn't reach the server. Your answers are still here. Try again.");
          return;
        }
      }
      setFormError(getErrorMessage(err, "Couldn't finish the setup. Please try again."));
    } finally {
      setSaving(false);
    }
  }

  if (ended) {
    return (
      <AuthShell label="Account setup">
        <div className="flex flex-col items-center gap-3 py-2 text-center">
          <LogIn className="h-8 w-8 text-primary" aria-hidden />
          <h1 className="text-lg font-semibold">Please sign in again</h1>
          <p className="text-sm text-muted-foreground">
            Your setup session ended. Sign in with your Student ID and the temporary password from your coordinator.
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
      <AuthShell label="Account setup">
        {loadError ? (
          <div className="flex flex-col gap-3 text-sm">
            <p role="alert" className="text-destructive">{loadError}</p>
            <Button onClick={() => setAttempt((n) => n + 1)}>Try again</Button>
          </div>
        ) : (
          <p className="text-sm text-muted-foreground">Opening your setup…</p>
        )}
      </AuthShell>
    );
  }

  const imported = info.kind === "IMPORTED";
  const strength = passwordStrength(form.newPassword);
  const showContactSection = info.needs.email || info.needs.contact;
  // Bilang ng bawat bahagi (1, 2, 3) ayon sa kung alin ang ipinapakita
  const contactStep = showContactSection ? 2 : 0;
  const privacyStep = 2 + (showContactSection ? 1 : 0);

  return (
    <AuthShell label="Account setup" onPrivacy={() => setPrivacyOpen(true)}>
      <form onSubmit={submit} noValidate className="flex flex-col gap-5 pb-24 sm:pb-0">
        <div>
          <h1 className="text-lg font-semibold">{imported ? "Set up your account" : "Choose your own password"}</h1>
          <p className="text-sm text-muted-foreground">
            Hi {info.firstName}! {imported ? "This takes about a minute. You only do this once." : "You signed in with a temporary password. Choose your own to continue."}
          </p>
        </div>

        {!online && (
          <Alert>
            <WifiOff aria-hidden />
            <AlertDescription>You're offline. Connect to the internet to finish setup. What you typed stays here.</AlertDescription>
          </Alert>
        )}

        {restored && (
          <p className="rounded-lg bg-muted p-3 text-sm" role="status">
            We kept what you typed. Enter your new password again.
          </p>
        )}

        <section aria-labelledby="setup-step-password" className="flex flex-col gap-3">
          <h2 id="setup-step-password" className="text-sm font-semibold">1. Your new password</h2>
          <FormField id="setup-newPassword" label="New password" required error={errors.newPassword}
            hint="At least 8 characters. Not your Student ID or your temporary password.">
            <div className="relative">
              <Input id="setup-newPassword" type={showPassword ? "text" : "password"} autoComplete="new-password"
                maxLength={72} value={form.newPassword} className="pr-11"
                onChange={(e) => set("newPassword", e.target.value)} {...describe("newPassword")} autoFocus />
              <button type="button" onClick={() => setShowPassword((v) => !v)}
                aria-label={showPassword ? "Hide password" : "Show password"}
                className="absolute inset-y-0 right-0 flex w-11 items-center justify-center text-muted-foreground hover:text-foreground">
                {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
              </button>
            </div>
          </FormField>
          {form.newPassword && (
            <div className="flex items-center gap-2 text-xs" aria-live="polite">
              <div className="flex h-1.5 w-24 overflow-hidden rounded-full bg-muted" aria-hidden>
                <div className={cn("h-full", strength.level === "weak" ? "w-1/3 bg-destructive"
                  : strength.level === "okay" ? "w-2/3 bg-amber-500" : "w-full bg-emerald-600")} />
              </div>
              <span className="text-muted-foreground">Strength: {strength.label}</span>
            </div>
          )}
          <FormField id="setup-confirmPassword" label="Confirm password" required error={errors.confirmPassword}>
            <Input id="setup-confirmPassword" type={showPassword ? "text" : "password"} autoComplete="new-password"
              maxLength={72} value={form.confirmPassword}
              onChange={(e) => set("confirmPassword", e.target.value)} {...describe("confirmPassword")} />
          </FormField>
        </section>

        {showContactSection && (
          <section aria-labelledby="setup-step-contact" className="flex flex-col gap-3 border-t pt-4">
            <h2 id="setup-step-contact" className="text-sm font-semibold">{contactStep}. How we reach you</h2>
            {info.needs.email && (
              <FormField id="setup-email" label="Email" required error={errors.email}
                hint={info.verifyAfter === "EMAIL"
                  ? "We'll send a link to this email. Your account opens when you click it. You can also sign in with it."
                  : info.verifyAfter === "MANUAL"
                    ? "You can also sign in with it. Your coordinator verifies your account after this step."
                    : "You can also sign in with it. Your coordinator sees it."}>
                <Input id="setup-email" type="email" inputMode="email" autoComplete="email" maxLength={255}
                  value={form.email} onChange={(e) => set("email", e.target.value)} {...describe("email")} />
              </FormField>
            )}
            {info.needs.contact && (
              <FormField id="setup-contact" label="Contact numbers" error={errors.contact}
                hint={`Optional. Example: 0917 123 4567. You can add up to ${setupMax(info)}.`}>
                <ContactNumbersEditor id="setup-contact" max={setupMax(info)} value={boxes(form.contact)}
                  onChange={(v) => set("contact", v.join(CONTACT_SEPARATOR))} />
              </FormField>
            )}
          </section>
        )}

        {info.needs.privacy && (
          <section aria-labelledby="setup-step-privacy"
            className={cn("flex flex-col gap-2 rounded-xl border p-3 text-sm", errors.privacyAccepted ? "border-destructive" : "bg-muted/40")}>
            <h2 id="setup-step-privacy" className="flex items-center gap-2 text-sm font-semibold">
              <ShieldCheck className="h-4 w-4 text-primary" aria-hidden /> {privacyStep}. Your data
            </h2>
            <label htmlFor="setup-privacyAccepted" className="flex cursor-pointer items-start gap-3 py-1">
              <input id="setup-privacyAccepted" type="checkbox" checked={form.privacyAccepted}
                onChange={(e) => set("privacyAccepted", e.target.checked)}
                className="mt-0.5 h-5 w-5 shrink-0 accent-primary" {...describe("privacyAccepted")} />
              <span className="font-medium">
                I have read and accept the Data Privacy Notice.<RequiredMark />
              </span>
            </label>
            {errors.privacyAccepted && (
              <p id="setup-privacyAccepted-error" className="text-xs text-destructive">{errors.privacyAccepted}</p>
            )}
          </section>
        )}

        <p className="text-xs text-muted-foreground">
          If you leave this page, your email and contact are kept in this tab for {SETUP_DRAFT_MINUTES} minutes.
          Your password is never saved, so you'd type it again.
        </p>

        {formError && (
          <p role="alert" className="rounded-lg bg-destructive/10 p-3 text-sm text-destructive">{formError}</p>
        )}

        {/* Nakadikit sa ibaba sa phone; ang link ng Privacy Notice ay laging katabi ng Finish */}
        <div className="fixed inset-x-0 bottom-0 z-10 border-t bg-background/95 p-4 backdrop-blur sm:static sm:border-0 sm:bg-transparent sm:p-0">
          <div className="mx-auto flex max-w-md flex-col gap-2 sm:flex-row-reverse sm:items-center">
            <Button type="submit" size="lg" disabled={saving || !online} className="w-full sm:w-auto sm:flex-1">
              {saving ? "Saving…" : <><CheckCircle2 aria-hidden /> Finish setup</>}
            </Button>
            <button type="button" onClick={() => setPrivacyOpen(true)}
              className="text-sm text-primary underline underline-offset-2 sm:mr-auto">
              Read the Data Privacy Notice
            </button>
          </div>
        </div>

        <p className="text-center text-sm text-muted-foreground">
          Not {info.firstName} {info.lastName}?{" "}
          <button type="button" className="text-primary underline underline-offset-2" onClick={() => {
            clearSetupDraft(info.studentNumber);
            clearSetupSession();
            navigate("/login", { replace: true });
          }}>
            Sign out
          </button>
        </p>
      </form>

      <PrivacySheet open={privacyOpen} onClose={() => setPrivacyOpen(false)}
        onAgree={info.needs.privacy ? () => { set("privacyAccepted", true); setPrivacyOpen(false); } : undefined} />
    </AuthShell>
  );
}
