import { useMemo, useState } from "react";
import { CaseSensitive, Check, Eraser, ListChecks, Minus, Plus, Tag, Trash2, Undo2, Users, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { Sheet, SheetContent, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { NATURE_OTHER_LABEL } from "@/lib/company";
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
      {(count > 0 || undoLabel) && (
        <div className="sticky bottom-0 z-20 -mx-1 mt-3 flex flex-wrap items-center gap-2 rounded-xl border bg-background/95 p-2 shadow-lg backdrop-blur pb-[max(env(safe-area-inset-bottom),0.5rem)]">
          {count > 0 && (
            <span className="flex items-center gap-1 text-sm font-medium">
              <ListChecks className="h-4 w-4" aria-hidden /> {count} selected
              <Button type="button" size="icon-sm" variant="ghost" aria-label="Clear selection" onClick={onClear}><X className="h-4 w-4" /></Button>
            </span>
          )}
          {count > 0 && (mobile
            ? <Button type="button" size="sm" onClick={() => setSheet(true)}>Actions</Button>
            : <div className="flex flex-wrap gap-2">{buttons}</div>)}
          {undoLabel && (
            <Button type="button" size="sm" variant="ghost" className="ml-auto" onClick={onUndo}>
              <Undo2 className="h-4 w-4" /> Undo: {undoLabel}
            </Button>
          )}
        </div>
      )}

      <Sheet open={sheet} onOpenChange={setSheet}>
        <SheetContent side="bottom" className="max-h-[85dvh] gap-3 overflow-y-auto rounded-t-2xl p-4 pb-[max(env(safe-area-inset-bottom),1rem)]">
          <SheetHeader className="p-0">
            <SheetTitle className="pr-8">{count} selected</SheetTitle>
          </SheetHeader>
          <div className="grid grid-cols-1 gap-2 [&>button]:h-11 [&>button]:justify-start">{buttons}</div>
        </SheetContent>
      </Sheet>

      {dialog === "nature" && (
        <NatureDialog count={count} natures={natures} onClose={() => setDialog(null)}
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

function NatureDialog({ count, natures, onClose, onApply }: {
  count: number; natures: Nature[]; onClose: () => void; onApply: (id: number, other: string) => void;
}) {
  const [id, setId] = useState("");
  const [other, setOther] = useState("");
  const isOther = natures.find((n) => String(n.id) === id)?.name.trim().toLowerCase() === "other";
  const otherError = isOther && !other.trim() ? "Please specify the nature of business." : "";
  return (
    <Dialog open onOpenChange={(o) => { if (!o) onClose(); }}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle className="pr-8">Set nature ({count})</DialogTitle>
          <DialogDescription>Replaces the nature of the selected rows, also suggested ones.</DialogDescription>
        </DialogHeader>
        <div className="flex flex-col gap-3">
          <NativeSelect aria-label="Nature" className="w-full" value={id} onChange={(e) => setId(e.target.value)}>
            <NativeSelectOption value="">Choose a nature</NativeSelectOption>
            {natures.map((n) => <NativeSelectOption key={n.id} value={String(n.id)}>{n.name}</NativeSelectOption>)}
          </NativeSelect>
          {isOther && (
            <label className="flex flex-col gap-1.5 text-sm">
              <span className="font-medium">{NATURE_OTHER_LABEL}</span>
              <Input value={other} maxLength={100} placeholder="e.g. Hospitality" onChange={(e) => setOther(e.target.value)} />
            </label>
          )}
        </div>
        <DialogFooter>
          <Button type="button" variant="outline" onClick={onClose}>Cancel</Button>
          <Button type="button" disabled={!id || !!otherError} onClick={() => onApply(Number(id), isOther ? other.trim() : "")}>Set nature</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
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
