import { useState } from "react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";

export interface RemoveTarget {
  companyId: number;
  companyName: string;
  studentId: number;
  name: string;
}

interface Props {
  target: RemoveTarget | null;
  onClose: () => void;
  onDone: () => void;
}

/**
 * Pag-alis ng student sa company. Bumabalik sa Approved; ang panahon sa kasaysayan ay isinasara (may opsyonal na
 * dahilan) at walang binubura na DTR, weekly report o evaluation.
 */
export function RemoveFromCompanyDialog({ target, onClose, onDone }: Props) {
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [seen, setSeen] = useState<RemoveTarget | null>(null);
  if (target !== seen) {
    setSeen(target);
    setReason("");
    setError("");
  }

  async function confirm() {
    if (!target) return;
    setBusy(true);
    setError("");
    try {
      await api.post(`/coordinator/companies/${target.companyId}/deployments/${target.studentId}/remove`, {
        reason: reason.trim() || null,
      });
      notify.success(`${target.name} was removed from ${target.companyName} and is back to Approved.`);
      onClose();
      onDone();
    } catch (err) {
      setError(getErrorMessage(err, "Couldn't remove the student."));
    } finally {
      setBusy(false);
    }
  }

  return (
    <AlertDialog open={target !== null} onOpenChange={(o) => { if (!o && !busy) onClose(); }}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Remove {target?.name} from {target?.companyName}?</AlertDialogTitle>
          <AlertDialogDescription>
            They go back to Approved. Their company history keeps this placement with today as the end date. DTRs,
            weekly reports and evaluations are not deleted.
          </AlertDialogDescription>
        </AlertDialogHeader>
        <div className="flex flex-col gap-2">
          <Label htmlFor="remove-reason">Reason (optional)</Label>
          <Textarea id="remove-reason" rows={2} maxLength={300} value={reason} onChange={(e) => setReason(e.target.value)} />
          {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
        </div>
        <AlertDialogFooter>
          <AlertDialogCancel disabled={busy}>Cancel</AlertDialogCancel>
          <AlertDialogAction variant="destructive" disabled={busy} onClick={() => void confirm()}>
            {busy ? "Removing..." : "Remove"}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}
