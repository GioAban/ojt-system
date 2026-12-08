import { useState, type FormEvent } from "react";
import { Eye, EyeOff, KeyRound, Loader2 } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage, getFieldErrors } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { passwordStrength } from "@/lib/passwordStrength";
import { passwordErrors, type PasswordForm } from "@/lib/staffProfile";
import { cn } from "@/lib/utils";
import { FormField } from "@/components/forms/FormField";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";

type Key = keyof PasswordForm;
const EMPTY: PasswordForm = { currentPassword: "", newPassword: "", confirmPassword: "" };

export const SIGNED_OUT_ELSEWHERE = "Password changed. Other devices will need to sign in again.";

interface Props {
  /** Hal. "/coordinator/profile/password" */
  endpoint: string;
  /** Coordinator: hindi puwedeng gamitin bilang password */
  employeeNumber?: string | null;
  /** Dagdag na linya sa ilalim (hal. tungkol sa Forgot password ng director) */
  footnote?: string;
}

/** Isang password field na may Show / Hide (kapareho ng Reset password) */
function PasswordInput({ id, value, onChange, autoComplete, show, onToggle, describe }: {
  id: string; value: string; onChange: (v: string) => void; autoComplete: string;
  show: boolean; onToggle: () => void; describe: Record<string, unknown>;
}) {
  return (
    <div className="relative">
      <Input id={id} type={show ? "text" : "password"} autoComplete={autoComplete} maxLength={200} value={value}
        onChange={(e) => onChange(e.target.value)} className="pr-10" {...describe} />
      <button
        type="button"
        onClick={onToggle}
        aria-label={show ? "Hide password" : "Show password"}
        aria-controls={id}
        className="absolute right-1 top-1/2 -translate-y-1/2 rounded p-1.5 text-muted-foreground outline-none hover:text-foreground focus-visible:ring-3 focus-visible:ring-ring/50 pointer-coarse:p-2.5"
      >
        {show ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
      </button>
    </div>
  );
}

/**
 * Batch 27: Change password ng coordinator at ng director. Ang server ang sumusuri ng current password (may
 * hangganan ang maling subok). Pagkapalit: bagong token para manatiling naka-sign in ang device na ito; ang ibang
 * device ay magsa-sign in ulit. Hindi kailanman itinatabi ang password (walang draft).
 */
export function ChangePasswordCard({ endpoint, employeeNumber, footnote }: Props) {
  const [form, setForm] = useState<PasswordForm>(EMPTY);
  const [errors, setErrors] = useState<Partial<Record<Key, string>>>({});
  const [formError, setFormError] = useState("");
  const [show, setShow] = useState<Record<Key, boolean>>({ currentPassword: false, newPassword: false, confirmPassword: false });
  const [saving, setSaving] = useState(false);
  const strength = passwordStrength(form.newPassword);

  function set(key: Key, value: string) {
    setForm((f) => ({ ...f, [key]: value }));
    if (errors[key]) setErrors((e) => ({ ...e, [key]: undefined }));
    setFormError("");
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    setFormError("");
    const found = passwordErrors(form, employeeNumber);
    setErrors(found);
    const first = (["currentPassword", "newPassword", "confirmPassword"] as Key[]).find((k) => found[k]);
    if (first) {
      document.getElementById(`cp-${first}`)?.focus();
      return;
    }
    if (typeof navigator !== "undefined" && navigator.onLine === false) {
      setFormError("You're offline. Connect to the internet to change your password.");
      return;
    }
    setSaving(true);
    try {
      const res = await api.post<{ token: string }>(endpoint, form);
      // Ang device na ito ay mananatiling naka-sign in gamit ang bagong token
      localStorage.setItem("token", res.data.token);
      setForm(EMPTY);
      setErrors({});
      setShow({ currentPassword: false, newPassword: false, confirmPassword: false });
      notify.success(SIGNED_OUT_ELSEWHERE);
    } catch (err) {
      const fe = getFieldErrors(err) as Partial<Record<Key, string>>;
      setErrors(fe);
      const firstErr = (["currentPassword", "newPassword", "confirmPassword"] as Key[]).find((k) => fe[k]);
      if (firstErr) document.getElementById(`cp-${firstErr}`)?.focus();
      else setFormError(getErrorMessage(err, "Couldn't change your password. Please try again."));
    } finally {
      setSaving(false);
    }
  }

  const describe = (key: Key) => (errors[key] ? { "aria-invalid": true, "aria-describedby": `cp-${key}-error` } : {});
  const toggle = (key: Key) => () => setShow((s) => ({ ...s, [key]: !s[key] }));

  return (
    <Card id="password" className="scroll-mt-20">
      <CardHeader>
        <CardTitle className="flex items-center gap-2 text-base">
          <KeyRound className="h-4 w-4 text-muted-foreground" aria-hidden /> Change password
        </CardTitle>
        <p className="text-xs text-muted-foreground">
          You'll stay signed in on this device. Other devices will need to sign in again.
        </p>
      </CardHeader>
      <CardContent>
        <form noValidate onSubmit={(e) => void submit(e)} className="flex flex-col gap-4">
          <FormField id="cp-currentPassword" label="Current password" required error={errors.currentPassword}>
            <PasswordInput id="cp-currentPassword" autoComplete="current-password" value={form.currentPassword}
              onChange={(v) => set("currentPassword", v)} show={show.currentPassword} onToggle={toggle("currentPassword")}
              describe={describe("currentPassword")} />
          </FormField>
          <FormField id="cp-newPassword" label="New password" required error={errors.newPassword}
            hint="At least 8 characters.">
            <PasswordInput id="cp-newPassword" autoComplete="new-password" value={form.newPassword}
              onChange={(v) => set("newPassword", v)} show={show.newPassword} onToggle={toggle("newPassword")}
              describe={describe("newPassword")} />
          </FormField>
          {form.newPassword && (
            <div className="-mt-2 flex items-center gap-2 text-xs" aria-live="polite">
              <div className="flex h-1.5 w-24 overflow-hidden rounded-full bg-muted" aria-hidden>
                <div className={cn("h-full", strength.level === "weak" ? "w-1/3 bg-destructive"
                  : strength.level === "okay" ? "w-2/3 bg-amber-500" : "w-full bg-emerald-600")} />
              </div>
              <span className="text-muted-foreground">Strength: {strength.label}</span>
            </div>
          )}
          <FormField id="cp-confirmPassword" label="Confirm new password" required error={errors.confirmPassword}>
            <PasswordInput id="cp-confirmPassword" autoComplete="new-password" value={form.confirmPassword}
              onChange={(v) => set("confirmPassword", v)} show={show.confirmPassword} onToggle={toggle("confirmPassword")}
              describe={describe("confirmPassword")} />
          </FormField>
          {formError && <p role="alert" className="rounded-lg bg-destructive/10 p-3 text-sm text-destructive">{formError}</p>}
          <div className="flex justify-end">
            <Button type="submit" disabled={saving} className="w-full sm:w-auto">
              {saving ? <><Loader2 className="h-4 w-4 animate-spin" /> Saving...</> : "Change password"}
            </Button>
          </div>
          {footnote && <p className="text-xs text-muted-foreground">{footnote}</p>}
        </form>
      </CardContent>
    </Card>
  );
}
