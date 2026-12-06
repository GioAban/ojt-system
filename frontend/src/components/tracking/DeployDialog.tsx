import { useState, type FormEvent } from "react";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { nowLocalInput } from "@/lib/dates";
import { PlacementProblem } from "@/components/companies/PlacementProblem";

interface Props {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Pangalan ng student, o hal. "3 students" sa bulk */
  who: string;
  /**
   * deploy = bagong pag-deploy: Confirm (ang pinili) o Skip (ngayon, itatala ng server).
   * edit = palitan ang naitalang petsa at oras.
   */
  mode: "deploy" | "edit";
  /** Kasalukuyang value sa edit mode ("2026-07-01T08:30" o petsa lang) */
  initial?: string | null;
  /** null = Skip (gagamitin ng server ang oras ngayon) */
  onConfirm: (deployedAt: string | null) => Promise<void>;
  /** Dagdag na paliwanag sa itaas (hal. ano ang mangyayari) */
  note?: string;
  /** Pangalan ng Confirm (default: "Confirm") */
  confirmLabel?: string;
  title?: string;
  /** Batch 17: para sa link sa Edit company kapag walang bakanteng slot */
  companyId?: number | null;
}

/**
 * Petsa at oras ng pag-deploy. Opsyonal sa pag-deploy (Skip = ngayon), puwedeng baguhin pagkatapos.
 * Ang value ay oras ng device ng coordinator (Manila), walang time zone.
 */
export function DeployDialog({ open, onOpenChange, who, mode, initial, onConfirm, note, confirmLabel, title, companyId }: Props) {
  const [value, setValue] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [seenOpen, setSeenOpen] = useState(false);

  // Bawat bukas: punan ng ngayon (deploy) o ng naitala (edit)
  if (open !== seenOpen) {
    setSeenOpen(open);
    if (open) {
      setError("");
      setValue(mode === "edit" && initial ? (initial.length <= 10 ? `${initial.slice(0, 10)}T08:00` : initial.slice(0, 16)) : nowLocalInput());
    }
  }

  async function run(deployedAt: string | null) {
    setBusy(true);
    setError("");
    try {
      await onConfirm(deployedAt);
      onOpenChange(false);
    } catch (err) {
      setError(err instanceof Error && err.message ? err.message : "Couldn't save the deploy date.");
    } finally {
      setBusy(false);
    }
  }

  function submit(e: FormEvent) {
    e.preventDefault();
    if (mode === "edit" && !value) {
      setError("Please enter the deploy date and time.");
      return;
    }
    void run(value || null);
  }

  return (
    <Dialog open={open} onOpenChange={(o) => { if (!busy) onOpenChange(o); }}>
      <DialogContent className="sm:max-w-md">
        <form onSubmit={submit} className="flex flex-col gap-4">
          <DialogHeader>
            <DialogTitle>{title ?? (mode === "edit" ? "Edit deploy date and time" : "Deploy date and time")}</DialogTitle>
            <DialogDescription>
              {note ? `${note} ` : ""}
              {mode === "edit"
                ? `When was ${who} deployed?`
                : `When was ${who} deployed? Skip to use the current date and time.`}
            </DialogDescription>
          </DialogHeader>

          <div className="flex flex-col gap-2">
            <Label htmlFor="deploy-at" required={mode === "edit"}>Deployed on</Label>
            <Input
              id="deploy-at"
              type="datetime-local"
              value={value}
              onChange={(e) => setValue(e.target.value)}
              autoFocus
            />
          </div>

          {error && <PlacementProblem message={error} companyId={companyId} />}

          <DialogFooter>
            {mode === "deploy" ? (
              <Button type="button" variant="outline" disabled={busy} onClick={() => void run(null)}>
                Skip
              </Button>
            ) : (
              <Button type="button" variant="outline" disabled={busy} onClick={() => onOpenChange(false)}>
                Cancel
              </Button>
            )}
            <Button type="submit" disabled={busy}>
              {busy ? "Saving..." : mode === "edit" ? "Save" : confirmLabel ?? "Confirm"}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
