import { useState } from "react";
import { resultCsv, resultFileName } from "@/lib/companyBulk";
import { mustType, removeText, typedOk } from "@/lib/companyRemove";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { downloadText } from "@/lib/safeCsv";
import type { CompanyMatch } from "@/types/companyListing";
import type { BulkItemsResult } from "@/types/students";
import { removeCompanies } from "@/components/companies/listing/api";
import { BulkResultDialog } from "@/components/students/BulkResultDialog";
import { ConfirmDialog } from "@/components/ConfirmDialog";
import { Input } from "@/components/ui/input";

/**
 * Batch 36: Remove ng isa o maraming company (iisang daan: bulk bar at menu ng hilera). Laging ipinapakita ang resulta,
 * kasama ang CSV ng mga pangalan, dahil walang Undo at mga id lang ang nasa log ng server.
 */
export function RemoveCompanies({ semesterId, targets, onClose, onDone }: {
  semesterId: number;
  /** null = sarado */
  targets: CompanyMatch[] | null;
  onClose: () => void;
  onDone: () => void;
}) {
  const [typed, setTyped] = useState("");
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<BulkItemsResult | null>(null);
  const text = removeText(targets ?? []);

  function close() {
    setTyped("");
    onClose();
  }

  async function run() {
    if (!targets || !typedOk(text.count, typed)) return;
    setBusy(true);
    try {
      setResult(await removeCompanies(semesterId, targets.map((c) => c.id)));
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't finish. Some companies may already be removed. Check the list."));
    } finally {
      setBusy(false);
      close();
      onDone();
    }
  }

  return (
    <>
      <ConfirmDialog open={targets !== null} loading={busy} destructive confirmDisabled={!typedOk(text.count, typed)}
        title={text.title} description={text.description} confirmLabel={text.confirm} onCancel={close} onConfirm={() => void run()}>
        <div className="flex flex-col gap-3 text-sm">
          <p className="rounded-lg border bg-muted/40 p-3 text-muted-foreground">{text.skipped}</p>
          {mustType(text.count) && (
            <label className="flex flex-col gap-1.5">
              <span>Type <strong>{text.count}</strong> to confirm</span>
              <Input inputMode="numeric" autoComplete="off" maxLength={4} value={typed} disabled={busy} onChange={(e) => setTyped(e.target.value)} />
            </label>
          )}
        </div>
      </ConfirmDialog>
      <BulkResultDialog result={result && { title: "Remove companies", doneLabel: "removed", data: result }} onClose={() => setResult(null)}
        onDownload={() => result && downloadText(resultCsv(result, "removed"), resultFileName("remove"))} />
    </>
  );
}
