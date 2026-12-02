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
  /** reason: opsyonal na dahilan (nakatala sa kasaysayan ng company) */
  onSave: (from: string, to: string, reason: string) => Promise<void>;
  /** Aling petsa ang pinindot (Company information: Date started o Date ended): iyon ang may focus at naka-highlight */
  focus?: "start" | "end";
}

/** Period of training: From = start of training, To = end of training. Parehong puwedeng blangko. */
export function TrainingPeriodDialog({ open, onOpenChange, studentName, from, to, onSave, focus }: Props) {
  const [fromValue, setFromValue] = useState("");
  const [toValue, setToValue] = useState("");
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [seenOpen, setSeenOpen] = useState(false);

  if (open !== seenOpen) {
    setSeenOpen(open);
    if (open) {
      setFromValue(from ?? "");
      setToValue(to ?? "");
      setReason("");
      setError("");
    }
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    // Parehong tuntunin ng server (TrainingDatesService)
    if (fromValue && toValue && toValue < fromValue) {
      setError("End of training can't be before the start.");
      return;
    }
    setBusy(true);
    setError("");
    try {
      await onSave(fromValue, toValue, reason.trim());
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
            <DialogTitle>{focus === "start" ? "Date started" : focus === "end" ? "Date ended" : "Period of training"}</DialogTitle>
            <DialogDescription>
              Set when {studentName}'s training starts and ends. Leave a date blank to clear it.
            </DialogDescription>
          </DialogHeader>
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="flex flex-col gap-2">
              <Label htmlFor="training-from">{focus ? "Date started" : "From"}</Label>
              <Input id="training-from" type="date" value={fromValue} autoFocus={focus === "start"}
                className={focus === "start" ? "ring-2 ring-ring/50" : undefined} onChange={(e) => setFromValue(e.target.value)} />
            </div>
            <div className="flex flex-col gap-2">
              <Label htmlFor="training-to">{focus ? "Date ended" : "To"}</Label>
              <Input id="training-to" type="date" min={fromValue || undefined} value={toValue} autoFocus={focus === "end"}
                className={focus === "end" ? "ring-2 ring-ring/50" : undefined} onChange={(e) => setToValue(e.target.value)} />
            </div>
          </div>
          <div className="flex flex-col gap-2">
            <Label htmlFor="training-reason">Reason (optional)</Label>
            <Input id="training-reason" maxLength={300} value={reason} placeholder="For example: started a week late"
              onChange={(e) => setReason(e.target.value)} />
          </div>
          <p className="text-xs text-muted-foreground">
            When {focus ? "Date started" : "From"} is blank, the deploy date is shown. When {focus ? "Date ended" : "To"} is
            blank, the completion date is shown once the OJT is
            completed. These dates appear on the DTR panel, the evaluation form and reports, and every change is kept in
            the company history. They don't change hours (those come from checked DTRs).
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
