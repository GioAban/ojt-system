import { useState, type FormEvent } from "react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogBody,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { RequiredMark } from "@/components/ui/label";

interface Props {
  open: boolean;
  currentEmail: string;
  onOpenChange: (open: boolean) => void;
  /** Naipadala ang link; ang bagong email ay naghihintay pa ng kumpirmasyon */
  onSent: (email: string) => void;
}

/**
 * Pagpapalit ng email: link sa bagong address. Gumagana pa ang luma hanggang mabuksan ang link,
 * kaya walang mawawala kung mali ang na-type.
 */
export function EmailChangeDialog({ open, currentEmail, onOpenChange, onSent }: Props) {
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setError("");
    if (!email.trim()) {
      setError("Enter your new email.");
      return;
    }
    if (!password) {
      setError("Enter your current password.");
      return;
    }
    setSaving(true);
    try {
      const res = await api.post<{ sentTo: string }>("/student/profile/email", { email: email.trim(), password });
      notify.success(`We sent a link to ${res.data.sentTo}. Open it to finish.`);
      setEmail("");
      setPassword("");
      onSent(res.data.sentTo);
      onOpenChange(false);
    } catch (err) {
      setError(getErrorMessage(err, "Couldn't send the link. Please try again."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent size="md">
        <form noValidate onSubmit={submit} className="flex min-h-0 flex-1 flex-col">
          <DialogHeader>
            <DialogTitle>Change your email</DialogTitle>
            <DialogDescription>
              We'll send a link to the new address. Until you open it, you keep logging in with {currentEmail}.
            </DialogDescription>
          </DialogHeader>
          <DialogBody className="flex flex-col gap-4">
            <div className="flex flex-col gap-1.5">
              <label htmlFor="ec-email" className="text-sm font-medium">New email<RequiredMark /></label>
              <Input id="ec-email" type="email" autoComplete="email" inputMode="email" maxLength={255} value={email}
                onChange={(e) => setEmail(e.target.value)} />
            </div>
            <div className="flex flex-col gap-1.5">
              <label htmlFor="ec-password" className="text-sm font-medium">Current password<RequiredMark /></label>
              <Input id="ec-password" type="password" autoComplete="current-password" value={password}
                onChange={(e) => setPassword(e.target.value)} />
              <p className="text-xs text-muted-foreground">To make sure it's really you.</p>
            </div>
            {error && <p role="alert" className="rounded-lg bg-destructive/10 p-3 text-sm text-destructive">{error}</p>}
          </DialogBody>
          <DialogFooter>
            <Button type="button" variant="ghost" onClick={() => onOpenChange(false)}>Cancel</Button>
            <Button type="submit" disabled={saving}>{saving ? "Sending..." : "Send link"}</Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
