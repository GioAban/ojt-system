import { useState } from "react";
import { Archive, ArchiveRestore, Download, Eraser, Sparkles, Tag, Trash2 } from "lucide-react";
import { ARCHIVED_TOOLTIP } from "@/lib/archivedSemester";
import { NATURE_NOT_SPECIFIED } from "@/lib/company";
import {
  clearNature, companies, firstNames, type NatureChange, type NatureOption, type NatureUndo, overLimit, resultCsv,
  resultFileName, setNature, suggestChanges, undoOf, wholeCompany, willRun,
} from "@/lib/companyBulk";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { downloadText } from "@/lib/safeCsv";
import type { CompanyMatch } from "@/types/companyListing";
import type { BulkItemsResult } from "@/types/students";
import { useIsMobile } from "@/hooks/use-mobile";
import { bulkArchive, bulkNature } from "@/components/companies/listing/api";
import { BulkBarShell } from "@/components/companies/bulk/BulkBarShell";
import { NatureDialog } from "@/components/companies/bulk/NatureDialog";
import { BulkResultDialog } from "@/components/students/BulkResultDialog";
import { ConfirmDialog } from "@/components/ConfirmDialog";
import { Button } from "@/components/ui/button";

type Ask = "nature" | "clear" | "suggest" | "archive" | "restore";

/**
 * Batch 36: mga bulk action ng Company & department list. Ang nature ay may Undo (huling gawa lang, nawawala sa refresh);
 * ang Archive ay binabawi ng Restore. Bawat company ay sinusuri ng server; ang hindi nagawa ay may dahilan.
 */
export function CompanyBulkBar({ semesterId, selected, natures, filtered, online, readOnly, onClear, onDone, onExport, onRemove }: {
  semesterId: number;
  selected: CompanyMatch[];
  natures: NatureOption[];
  filtered: boolean;
  online: boolean;
  /** Naka-archive ang semester: Export lang */
  readOnly: boolean;
  onClear: () => void;
  /** May nabago (o posibleng nabago): kunin ulit ang listahan */
  onDone: () => void;
  onExport: (format: "xlsx" | "csv") => Promise<void>;
  onRemove: () => void;
}) {
  const mobile = useIsMobile();
  const [sheet, setSheet] = useState(false);
  const [ask, setAsk] = useState<Ask | null>(null);
  const [busy, setBusy] = useState(false);
  const [undo, setUndo] = useState<NatureUndo | null>(null);
  const [result, setResult] = useState<{ title: string; doneLabel: string; file: string; data: BulkItemsResult } | null>(null);

  const n = selected.length;
  const locked = readOnly || !online || busy;
  const why = readOnly ? ARCHIVED_TOOLTIP : !online ? "Needs a connection" : undefined;
  const withNature = selected.filter((c) => c.natureId !== null).length;
  const archived = selected.filter((c) => c.archived).length;
  const suggestion = ask === "suggest" ? suggestChanges(selected, natures) : null;

  const open = (a: Ask) => { setSheet(false); setAsk(a); };

  async function run(title: string, doneLabel: string, file: string, work: () => Promise<BulkItemsResult>) {
    setBusy(true);
    try {
      const data = await work();
      if (data.skipped > 0) setResult({ title, doneLabel, file, data });
      else notify.success(`${companies(data.done)} ${doneLabel}.`);
      onClear();
      // Ang Undo ay para sa huling gawa lang (pinapalitan ito ng changeNature)
      setUndo(null);
      return data;
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't finish. Check the list, then try again."));
      return null;
    } finally {
      setBusy(false);
      setAsk(null);
      onDone();
    }
  }

  async function changeNature(title: string, items: NatureChange[]) {
    const data = await run(title, "updated", "nature", () => bulkNature(semesterId, items));
    if (data && data.done > 0) setUndo(undoOf(title, items, data, natures));
  }

  async function doUndo() {
    if (!undo) return;
    const { items, lost } = undo;
    const data = await run("Undo", "changed back", "nature-undo", () => bulkNature(semesterId, items));
    if (data && lost > 0) notify.info(`${companies(lost)} couldn't be changed back: the old "Other" had no description.`);
  }

  async function exportNow(format: "xlsx" | "csv") {
    setSheet(false);
    setBusy(true);
    try {
      await onExport(format);
    } catch (err) {
      notify.error(err instanceof Error ? err.message : "Couldn't download the file.");
    } finally {
      setBusy(false);
    }
  }

  const buttons = (
    <>
      <Button type="button" size="sm" variant="outline" disabled={locked} title={why} onClick={() => open("nature")}><Tag className="h-4 w-4" /> Set nature</Button>
      <Button type="button" size="sm" variant="outline" disabled={locked || withNature === n} title={why} onClick={() => open("suggest")}>
        <Sparkles className="h-4 w-4" /> Suggest nature
      </Button>
      <Button type="button" size="sm" variant="outline" disabled={locked || withNature === 0} title={why} onClick={() => open("clear")}>
        <Eraser className="h-4 w-4" /> Clear nature
      </Button>
      {archived < n && (
        <Button type="button" size="sm" variant="outline" disabled={locked} title={why} onClick={() => open("archive")}><Archive className="h-4 w-4" /> Archive</Button>
      )}
      {archived > 0 && (
        <Button type="button" size="sm" variant="outline" disabled={locked} title={why} onClick={() => open("restore")}><ArchiveRestore className="h-4 w-4" /> Restore</Button>
      )}
      <Button type="button" size="sm" variant="outline" disabled={!online || busy} onClick={() => void exportNow("xlsx")}><Download className="h-4 w-4" /> Export Excel</Button>
      <Button type="button" size="sm" variant="outline" disabled={!online || busy} onClick={() => void exportNow("csv")}><Download className="h-4 w-4" /> Export CSV</Button>
      <Button type="button" size="sm" variant="outline" className="text-destructive" disabled={locked} title={why}
        onClick={() => { setSheet(false); onRemove(); }}>
        <Trash2 className="h-4 w-4" /> Remove
      </Button>
    </>
  );

  const ids = selected.map((c) => c.id);
  const tail = overLimit(n) + wholeCompany(filtered);

  return (
    <>
      <BulkBarShell count={n} label={`${companies(n)} selected`} mobile={mobile} buttons={buttons} sheetOpen={sheet && n > 0}
        onSheetChange={setSheet} undoLabel={undo?.label ?? null} undoDisabled={locked} onUndo={() => void doUndo()} onClear={onClear} />

      {ask === "nature" && (
        <NatureDialog count={willRun(n)} natures={natures} onClose={() => setAsk(null)}
          description={`Sets the nature of ${companies(willRun(n))}.${withNature > 0 ? ` ${withNature} already ${withNature === 1 ? "has" : "have"} one, which will be replaced.` : ""}${tail}`}
          onApply={(id, other) => { setAsk(null); void changeNature("Set nature", setNature(selected, id, other)); }} />
      )}
      <ConfirmDialog open={ask === "clear"} loading={busy} title={`Clear the nature of ${companies(willRun(n))}?`}
        description={`They'll show as "${NATURE_NOT_SPECIFIED}". ${firstNames(selected)}.${tail}`} confirmLabel="Clear nature"
        onCancel={() => setAsk(null)} onConfirm={() => void changeNature("Clear nature", clearNature(selected))} />
      <ConfirmDialog open={suggestion !== null} loading={busy} title="Suggest nature"
        description={`Based on the company name only. Companies that already have a nature don't change.${overLimit(suggestion?.items.length ?? 0)}`}
        confirmLabel={suggestion?.items.length ? `Set ${companies(willRun(suggestion.items.length))}` : "OK"}
        onCancel={() => setAsk(null)}
        onConfirm={() => {
          if (!suggestion || suggestion.items.length === 0) setAsk(null);
          else void changeNature("Suggest nature", suggestion.items);
        }}>
        {suggestion && (
          <ul className="flex flex-col gap-1 rounded-lg border bg-muted/40 p-3 text-sm">
            {suggestion.byNature.map((x) => <li key={x.name} className="flex justify-between gap-3"><span>{x.name}</span><span className="tabular-nums">{x.count}</span></li>)}
            {suggestion.blank > 0 && <li className="flex justify-between gap-3 text-muted-foreground"><span>No suggestion (stays {NATURE_NOT_SPECIFIED})</span><span className="tabular-nums">{suggestion.blank}</span></li>}
            {suggestion.kept > 0 && <li className="flex justify-between gap-3 text-muted-foreground"><span>Not changed (has a nature, or archived)</span><span className="tabular-nums">{suggestion.kept}</span></li>}
          </ul>
        )}
      </ConfirmDialog>
      <ConfirmDialog open={ask === "archive"} loading={busy} title={`Archive ${companies(willRun(n))}?`}
        description={`Archived companies can't take new students. You can restore them later. Companies with students placed are skipped. ${firstNames(selected)}.${tail}`}
        confirmLabel="Archive" onCancel={() => setAsk(null)}
        onConfirm={() => void run("Archive", "archived", "archive", () => bulkArchive(semesterId, ids, "archive"))} />
      <ConfirmDialog open={ask === "restore"} loading={busy} title={`Restore ${companies(willRun(n))}?`}
        description={`They'll be available for new students again. ${firstNames(selected)}.${tail}`}
        confirmLabel="Restore" onCancel={() => setAsk(null)}
        onConfirm={() => void run("Restore", "restored", "restore", () => bulkArchive(semesterId, ids, "restore"))} />

      <BulkResultDialog result={result} onClose={() => setResult(null)}
        onDownload={() => result && downloadText(resultCsv(result.data, result.doneLabel), resultFileName(result.file))} />
    </>
  );
}
