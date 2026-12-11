import { useMemo, useState } from "react";
import { CaseSensitive, Check, Eraser, Minus, Plus, Tag, Trash2, Users } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { BulkBarShell } from "@/components/companies/bulk/BulkBarShell";
import { NatureDialog } from "@/components/companies/bulk/NatureDialog";
import type { Nature, ReviewRow } from "@/lib/companyImport";
import { CASE_FIELDS, casePreview, type BulkAction, type CaseField } from "@/lib/companyImportView";

/**
 * Batch 35: ang mga bulk action sa mga napiling row ng company import. Sa desktop ay bar sa ibaba; sa phone ay bar na
 * may "Actions" na nagbubukas ng bottom sheet. Lahat ay may Undo (ang huling 20).
 */
export function BulkActions({ selectedRows, natures, mobile, undoLabel, onUndo, onClear, onAction }: {
  selectedRows: ReviewRow[];
  natures: Nature[];
  mobile: boolean;
  undoLabel: string | null;
  onUndo: () => void;
  onClear: () => void;
  onAction: (a: BulkAction) => void;
}) {
  const [sheet, setSheet] = useState(false);
  const [dialog, setDialog] = useState<null | "nature" | "slots" | "case">(null);
  const count = selectedRows.length;
  const suggested = selectedRows.filter((r) => r.natureSuggested && r.natureId != null).length;

  const act = (a: BulkAction) => { setSheet(false); onAction(a); };
  const open = (d: "nature" | "slots" | "case") => { setSheet(false); setDialog(d); };

  const buttons = (
    <>
      <Button type="button" size="sm" variant="outline" onClick={() => open("nature")}><Tag className="h-4 w-4" /> Set nature</Button>
      <Button type="button" size="sm" variant="outline" onClick={() => act({ kind: "clearNature" })}><Eraser className="h-4 w-4" /> Clear nature</Button>
      <Button type="button" size="sm" variant="outline" disabled={suggested === 0} onClick={() => act({ kind: "confirmSuggestions" })}>
        <Check className="h-4 w-4" /> Confirm suggestions{suggested ? ` (${suggested})` : ""}
      </Button>
      <Button type="button" size="sm" variant="outline" onClick={() => act({ kind: "include" })}><Plus className="h-4 w-4" /> Include</Button>
      <Button type="button" size="sm" variant="outline" onClick={() => act({ kind: "exclude" })}><Minus className="h-4 w-4" /> Exclude</Button>
      <Button type="button" size="sm" variant="outline" onClick={() => open("slots")}><Users className="h-4 w-4" /> Set slots</Button>
      <Button type="button" size="sm" variant="outline" onClick={() => open("case")}><CaseSensitive className="h-4 w-4" /> Fix capitalisation</Button>
      <Button type="button" size="sm" variant="outline" className="text-destructive" onClick={() => act({ kind: "remove" })}>
        <Trash2 className="h-4 w-4" /> Remove
      </Button>
    </>
  );

  return (
    <>
      <BulkBarShell count={count} label={`${count} selected`} mobile={mobile} buttons={buttons} sheetOpen={sheet}
        onSheetChange={setSheet} undoLabel={undoLabel} onUndo={onUndo} onClear={onClear} />

      {dialog === "nature" && (
        <NatureDialog count={count} natures={natures} description="Replaces the nature of the selected rows, also suggested ones."
          onClose={() => setDialog(null)}
          onApply={(natureId, natureOther) => { setDialog(null); onAction({ kind: "setNature", natureId, natureOther }); }} />
      )}
      {dialog === "slots" && (
        <SlotsDialog count={count} onClose={() => setDialog(null)}
          onApply={(slots) => { setDialog(null); onAction({ kind: "setSlots", slots }); }} />
      )}
      {dialog === "case" && (
        <CaseDialog rows={selectedRows} onClose={() => setDialog(null)}
          onApply={(fields) => { setDialog(null); onAction({ kind: "fixCase", fields }); }} />
      )}
    </>
  );
}

function SlotsDialog({ count, onClose, onApply }: { count: number; onClose: () => void; onApply: (slots: string) => void }) {
  const [v, setV] = useState("");
  const n = Number(v);
  const bad = v !== "" && (!Number.isInteger(n) || n < 1 || n > 500);
  return (
    <Dialog open onOpenChange={(o) => { if (!o) onClose(); }}>
      <DialogContent className="sm:max-w-sm">
        <DialogHeader>
          <DialogTitle className="pr-8">Set slots ({count})</DialogTitle>
          <DialogDescription>1 to 500. Leave it blank for no slots yet (set them later in Edit company).</DialogDescription>
        </DialogHeader>
        <Input aria-label="Slots" inputMode="numeric" maxLength={3} value={v} aria-invalid={bad}
          onChange={(e) => setV(e.target.value.replace(/\D/g, ""))} />
        {bad && <p className="text-xs text-destructive">Slots must be a number from 1 to 500.</p>}
        <DialogFooter>
          <Button type="button" variant="outline" onClick={onClose}>Cancel</Button>
          <Button type="button" disabled={bad} onClick={() => onApply(v)}>{v ? "Set slots" : "Clear slots"}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function CaseDialog({ rows, onClose, onApply }: { rows: ReviewRow[]; onClose: () => void; onApply: (f: CaseField[]) => void }) {
  const [fields, setFields] = useState<CaseField[]>(CASE_FIELDS.map((f) => f.key));
  const changes = useMemo(() => casePreview(rows, fields), [rows, fields]);
  return (
    <Dialog open onOpenChange={(o) => { if (!o) onClose(); }}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle className="pr-8">Fix capitalisation</DialogTitle>
          <DialogDescription>
            Only cells in ALL CAPS or all lowercase change. Acronyms like SSS, COMELEC, DTI and LGU stay. Spelling isn't changed.
          </DialogDescription>
        </DialogHeader>
        <fieldset className="flex flex-wrap gap-x-4 gap-y-2 text-sm">
          <legend className="sr-only">Columns</legend>
          {CASE_FIELDS.map((f) => (
            <label key={f.key} className="flex items-center gap-2">
              <input type="checkbox" className="h-4 w-4 accent-primary" checked={fields.includes(f.key)}
                onChange={() => setFields((x) => (x.includes(f.key) ? x.filter((k) => k !== f.key) : [...x, f.key]))} />
              {f.label}
            </label>
          ))}
        </fieldset>
        <div className="rounded-lg border bg-muted/40 p-3 text-sm">
          <p className="font-medium">{changes.length === 0 ? "Nothing to change." : `${changes.length} value${changes.length === 1 ? "" : "s"} will change`}</p>
          <ul className="mt-2 flex flex-col gap-1 text-xs">
            {changes.slice(0, 5).map((c, i) => (
              <li key={i} className="break-words"><span className="text-muted-foreground">Line {c.line}: {c.before} →</span> {c.after}</li>
            ))}
          </ul>
        </div>
        <DialogFooter>
          <Button type="button" variant="outline" onClick={onClose}>Cancel</Button>
          <Button type="button" disabled={changes.length === 0} onClick={() => onApply(fields)}>Change {changes.length}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
