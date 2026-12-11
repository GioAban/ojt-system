import { CheckCircle2, MailWarning, XCircle } from "lucide-react";
import type { BulkItemsResult } from "@/types/students";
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

interface Props {
  /** null = sarado */
  result: { title: string; doneLabel: string; data: BulkItemsResult } | null;
  onClose: () => void;
  /** Batch 36: i-download ang buong resulta (CSV) */
  onDownload?: () => void;
}

/** Resulta ng bulk na action: ilan ang nagawa, at bawat hindi nagawa kasama ang dahilan */
export function BulkResultDialog({ result, onClose, onDownload }: Props) {
  const data = result?.data;
  const failed = data?.results.filter((r) => !r.ok) ?? [];
  // Nagawa pero may dapat malaman (hal. napunta sa Needs approval, o hindi naipadala ang email)
  const notes = data?.results.filter((r) => r.ok && (r.reason || r.emailSent === false)) ?? [];

  return (
    <Dialog open={result !== null} onOpenChange={(open) => { if (!open) onClose(); }}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle className="pr-8">{result?.title}</DialogTitle>
          <DialogDescription>
            {data ? `${data.done} ${result?.doneLabel}, ${data.skipped} not done.` : ""}
          </DialogDescription>
        </DialogHeader>
        <DialogBody className="flex max-h-[55dvh] flex-col gap-4 overflow-y-auto">
          {failed.length > 0 && (
            <section>
              <h3 className="mb-2 text-sm font-semibold">Not done</h3>
              <ul className="flex flex-col gap-2">
                {failed.map((r, i) => (
                  <li key={`${r.id ?? "x"}-${i}`} className="flex gap-2 rounded-lg border p-2.5 text-sm">
                    <XCircle className="mt-0.5 h-4 w-4 shrink-0 text-destructive" />
                    <div className="min-w-0">
                      {r.name && <p className="font-medium">{r.name}</p>}
                      <p className="text-muted-foreground">{r.reason}</p>
                    </div>
                  </li>
                ))}
              </ul>
            </section>
          )}
          {notes.length > 0 && (
            <section>
              <h3 className="mb-2 text-sm font-semibold">Done, with a note</h3>
              <ul className="flex flex-col gap-2">
                {notes.map((r, i) => (
                  <li key={`${r.id ?? "x"}-n${i}`} className="flex gap-2 rounded-lg border p-2.5 text-sm">
                    {r.emailSent === false ? (
                      <MailWarning className="mt-0.5 h-4 w-4 shrink-0 text-amber-600" />
                    ) : (
                      <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600" />
                    )}
                    <div className="min-w-0">
                      {r.name && <p className="font-medium">{r.name}</p>}
                      {r.reason && <p className="text-muted-foreground">{r.reason}</p>}
                      {r.emailSent === false && (
                        <p className="text-muted-foreground">
                          We couldn't send the "account ready" email. Let the student know they can log in.
                        </p>
                      )}
                    </div>
                  </li>
                ))}
              </ul>
            </section>
          )}
        </DialogBody>
        <DialogFooter>
          {onDownload && <Button type="button" variant="outline" onClick={onDownload}>Download results (CSV)</Button>}
          <Button type="button" onClick={onClose}>OK</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
