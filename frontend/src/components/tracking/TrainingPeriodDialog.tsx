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

interface Props {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  studentName: string;
  /** Ang naka-save lang (hindi ang kapalit na deployed / completed date) */
  from: string | null;
  to: string | null;
  onSave: (from: string, to: string) => Promise<void>;
}

/** Period of training: From = start of training, To = end of training. Parehong puwedeng blangko. */
export function TrainingPeriodDialog({ open, onOpenChange, studentName, from, to, onSave }: Props) {
  const [fromValue, setFromValue] = useState("");
  const [toValue, setToValue] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [seenOpen, setSeenOpen] = useState(false);

  if (open !== seenOpen) {
    setSeenOpen(open);
    if (open) {
      setFromValue(from ?? "");
      setToValue(to ?? "");
      setError("");
    }
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError("");
    try {
      await onSave(fromValue, toValue);
      onOpenChange(false);
    } catch (err) {
      setError(err instanceof Error && err.message ? err.message : "Couldn't save the training period.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog open={open} onOpenChange={(o) => { if (!busy) onOpenChange(o); }}>
      <DialogContent className="sm:max-w-md">
        <form onSubmit={submit} className="flex flex-col gap-4">
          <DialogHeader>
            <DialogTitle>Period of training</DialogTitle>
            <DialogDescription>
              Set when {studentName}'s training starts and ends. Leave a date blank to clear it.
            </DialogDescription>
          </DialogHeader>
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="flex flex-col gap-2">
              <Label htmlFor="training-from">From</Label>
              <Input id="training-from" type="date" value={fromValue} onChange={(e) => setFromValue(e.target.value)} />
            </div>
            <div className="flex flex-col gap-2">
              <Label htmlFor="training-to">To</Label>
              <Input id="training-to" type="date" value={toValue} onChange={(e) => setToValue(e.target.value)} />
            </div>
          </div>
          <p className="text-xs text-muted-foreground">
            When From is blank, the deploy date is shown. When To is blank, the completion date is shown once the OJT is completed.
          </p>
          {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
          <DialogFooter>
            <Button type="button" variant="outline" disabled={busy} onClick={() => onOpenChange(false)}>Cancel</Button>
            <Button type="submit" disabled={busy}>{busy ? "Saving..." : "Save"}</Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
