import { useEffect, useState, type FormEvent } from "react";
import { Navigate, useNavigate } from "react-router-dom";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { markPasswordOk } from "@/lib/studentSession";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { RequiredMark } from "@/components/ui/label";

/**
 * Pagpapalit ng password ng student na naka-sign in (mula sa Profile). Batch 16: ang pansamantalang password ay sa
 * /setup na pinapalitan (walang session), kaya dito ay ang kasalukuyang password ang hinihingi.
 * Google account na walang sariling password (Batch 10): "Set a password", walang hinihinging luma.
 */
export default function ChangePassword() {
  const navigate = useNavigate();
  const loggedIn = Boolean(localStorage.getItem("token"));
  const [current, setCurrent] = useState("");
  const [next, setNext] = useState("");
  const [confirm, setConfirm] = useState("");
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);
  // null = tinitingnan pa; true = Google account na wala pang password
  const [setMode, setSetMode] = useState<boolean | null>(null);

  useEffect(() => {
    if (!loggedIn) return;
    let cancelled = false;
    api
      .get<{ passwordLogin: boolean }>("/student/password/status")
      .then((res) => !cancelled && setSetMode(res.data.passwordLogin === false))
      .catch(() => !cancelled && setSetMode(false));
    return () => {
      cancelled = true;
    };
  }, [loggedIn]);

  async function submitSet(e: FormEvent) {
    e.preventDefault();
    setError("");
    if (next.length < 8) return setError("Password must be at least 8 characters.");
    if (next !== confirm) return setError("Passwords don't match.");
    setSaving(true);
    try {
      await api.post("/student/password/set", { password: next, confirmPassword: confirm });
      notify.success("Password set. You can now also sign in with your email or Student ID.");
      navigate("/profile", { replace: true });
    } catch (err) {
      setError(getErrorMessage(err, "Couldn't set the password."));
    } finally {
      setSaving(false);
    }
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    setError("");
    if (next.length < 8) return setError("New password must be at least 8 characters.");
    if (next !== confirm) return setError("The new passwords don't match.");
    if (next === current) return setError("Choose a password different from your current one.");

    setSaving(true);
    try {
      await api.post("/student/change-password", { currentPassword: current, newPassword: next });
      notify.success("Password changed.");
      markPasswordOk();
      navigate("/profile", { replace: true });
    } catch (err) {
      setError(getErrorMessage(err, "Couldn't change the password."));
    } finally {
      setSaving(false);
    }
  }

  if (!loggedIn) return <Navigate to="/login" replace />;
  if (setMode === null) return null;

  if (setMode) {
    return (
      <main className="flex min-h-dvh items-start justify-center bg-muted/30 px-4 py-8 sm:items-center sm:p-4">
        <form onSubmit={submitSet} noValidate className="flex w-full max-w-sm flex-col gap-4 rounded-xl border bg-card p-5 shadow-sm sm:p-6">
          <div>
            <h1 className="text-lg font-semibold">Set a password</h1>
            <p className="text-sm text-muted-foreground">
              You sign in with Google. A password lets you also sign in with your email or Student ID. You can keep
              using Google.
            </p>
          </div>
          <label className="flex flex-col gap-1 text-sm">
            <span className="font-medium">New password<RequiredMark /></span>
            <Input type="password" autoComplete="new-password" maxLength={72} value={next} onChange={(e) => setNext(e.target.value)} autoFocus />
            <span className="text-xs text-muted-foreground">At least 8 characters. Don't use your Student ID.</span>
          </label>
          <label className="flex flex-col gap-1 text-sm">
            <span className="font-medium">Confirm password<RequiredMark /></span>
            <Input type="password" autoComplete="new-password" maxLength={72} value={confirm} onChange={(e) => setConfirm(e.target.value)} />
          </label>
          {error && <p className="text-sm text-destructive">{error}</p>}
          <Button type="submit" disabled={saving || !next || !confirm}>
            {saving ? "Saving..." : "Set password"}
          </Button>
          <Button type="button" variant="ghost" onClick={() => navigate("/profile")}>
            Cancel
          </Button>
        </form>
      </main>
    );
  }

  return (
    <main className="flex min-h-dvh items-start justify-center bg-muted/30 px-4 py-8 sm:items-center sm:p-4">
      <form onSubmit={submit} noValidate className="flex w-full max-w-sm flex-col gap-4 rounded-xl border bg-card p-5 shadow-sm sm:p-6">
        <div>
          <h1 className="text-lg font-semibold">Change password</h1>
          <p className="text-sm text-muted-foreground">Enter your current password, then choose a new one.</p>
        </div>
        <label className="flex flex-col gap-1 text-sm">
          <span className="font-medium">Current password<RequiredMark /></span>
          <Input type="password" autoComplete="current-password" value={current} onChange={(e) => setCurrent(e.target.value)} autoFocus />
        </label>
        <label className="flex flex-col gap-1 text-sm">
          <span className="font-medium">New password<RequiredMark /></span>
          <Input type="password" autoComplete="new-password" maxLength={72} value={next} onChange={(e) => setNext(e.target.value)} />
          <span className="text-xs text-muted-foreground">At least 8 characters.</span>
        </label>
        <label className="flex flex-col gap-1 text-sm">
          <span className="font-medium">Confirm new password<RequiredMark /></span>
          <Input type="password" autoComplete="new-password" maxLength={72} value={confirm} onChange={(e) => setConfirm(e.target.value)} />
        </label>
        {error && <p className="text-sm text-destructive">{error}</p>}
        <Button type="submit" disabled={saving || !current || !next || !confirm}>
          {saving ? "Saving..." : "Change password"}
        </Button>
        <Button type="button" variant="ghost" onClick={() => navigate("/profile")}>
          Cancel
        </Button>
      </form>
    </main>
  );
}
