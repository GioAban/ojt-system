import { useState, type FormEvent, type KeyboardEvent, type ReactNode } from "react";
import { Loader2, Pencil } from "lucide-react";
import { bulkNature } from "@/components/companies/listing/api";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { NATURE_NOT_SPECIFIED, NATURE_OTHER_LABEL, NATURE_OTHER_MAX, isOtherNature, natureLabel } from "@/lib/company";
import type { NatureOption } from "@/lib/companyBulk";
import {
  NATURE_SAVE_FAILED, natureChangeOf, natureDraftError, natureDraftOf, natureLabelOf, natureSaveProblem,
  type NatureDraft, type NatureNow,
} from "@/lib/companyNatureEdit";
import { getErrorMessage } from "@/lib/errors";

interface NatureCellProps {
  semesterId: number;
  company: string;
  /** Ang nakikitang nature sa listahan */
  label: string | null;
  now: NatureNow;
  natures: NatureOption[];
  /** "cell" = popover sa table; "phone" = maliit na dialog */
  variant: "cell" | "phone";
  onSaved: (natureId: number | null, label: string | null) => void;
}

/**
 * Batch 37 (e): ang Nature of business sa Company & department list, binabago nang hindi binubuksan ang buong Edit
 * company. Isang company sa bulk path ng Batch 36 (POST /companies/bulk/nature), kaya pareho ang mga patakaran ng
 * server (Other at paliwanag, "Selected nature was not found.", naka-archive na semester o company, may nagbago na).
 * Ang tumatawag ang nagpapasya kung puwedeng mag-edit (online, hindi naka-archive ang semester o company).
 */
export function NatureCell({ semesterId, company, label, now, natures, variant, onSaved }: NatureCellProps) {
  const [open, setOpen] = useState(false);
  const [draft, setDraft] = useState<NatureDraft>(() => natureDraftOf(now, natures));
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const other = isOtherNature(natures, draft.natureId);

  function openChange(next: boolean) {
    if (busy) return;
    if (next) {
      setDraft(natureDraftOf(now, natures));
      setError("");
    }
    setOpen(next);
  }

  async function save(e?: FormEvent) {
    e?.preventDefault();
    if (busy) return;
    const problem = natureDraftError(draft, natures);
    if (problem) { setError(problem); return; }
    const change = natureChangeOf(now, draft, natures);
    if (!change) { setOpen(false); return; }
    setBusy(true);
    setError("");
    try {
      const res = await bulkNature(semesterId, [change]);
      const refused = natureSaveProblem(res);
      if (refused) { setError(refused); return; }
      onSaved(change.natureId, natureLabelOf(natures, change.natureId, change.natureOther));
      setOpen(false);
    } catch (err) {
      setError(getErrorMessage(err, NATURE_SAVE_FAILED));
    } finally {
      setBusy(false);
    }
  }

  // Enter sa dropdown ay nagse-save din (sa input ay sa form na mismo); ang Esc ay sa Popover/Dialog
  function onKeyDown(e: KeyboardEvent<HTMLFormElement>) {
    if (e.key === "Enter" && (e.target as HTMLElement).tagName === "SELECT") {
      e.preventDefault();
      void save();
    }
  }

  const fields = (
    <div className="flex flex-col gap-3">
      <NativeSelect aria-label="Nature of business" className="w-full" value={draft.natureId} disabled={busy}
        aria-invalid={Boolean(error) && !other}
        onChange={(e) => { setDraft((d) => ({ ...d, natureId: e.target.value })); setError(""); }}>
        <NativeSelectOption value="">{NATURE_NOT_SPECIFIED}</NativeSelectOption>
        {natures.map((n) => <NativeSelectOption key={n.id} value={String(n.id)}>{n.name}</NativeSelectOption>)}
      </NativeSelect>
      {other && (
        <label className="flex flex-col gap-1.5 text-sm">
          <span className="font-medium">{NATURE_OTHER_LABEL}</span>
          <Input value={draft.other} maxLength={NATURE_OTHER_MAX} placeholder="e.g. Hospitality" disabled={busy}
            aria-invalid={Boolean(error)} autoFocus
            onChange={(e) => { setDraft((d) => ({ ...d, other: e.target.value })); setError(""); }} />
        </label>
      )}
      {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
    </div>
  );

  const buttons = (
    <>
      <Button type="button" variant="outline" disabled={busy} onClick={() => setOpen(false)}>Cancel</Button>
      <Button type="submit" disabled={busy}>{busy && <Loader2 className="h-4 w-4 animate-spin" />} Save</Button>
    </>
  );

  const form = (body: ReactNode) => <form noValidate onSubmit={(e) => void save(e)} onKeyDown={onKeyDown}>{body}</form>;
  const shown = natureLabel(label);

  if (variant === "phone") {
    return (
      <>
        <button type="button" onClick={() => openChange(true)} aria-label={`Edit Nature of business of ${company}`}
          className="inline-flex min-h-11 w-full items-start gap-1.5 text-left">
          <span className="min-w-0 flex-1">{shown}</span>
          <Pencil className="mt-1 h-3.5 w-3.5 shrink-0 text-muted-foreground" aria-hidden />
        </button>
        <Dialog open={open} onOpenChange={openChange}>
          <DialogContent>
            {form(
              <div className="flex flex-col gap-4">
                <DialogHeader>
                  <DialogTitle>Nature of business</DialogTitle>
                  <DialogDescription>{company}</DialogDescription>
                </DialogHeader>
                {fields}
                <DialogFooter>{buttons}</DialogFooter>
              </div>,
            )}
          </DialogContent>
        </Dialog>
      </>
    );
  }

  return (
    <Popover open={open} onOpenChange={openChange}>
      <PopoverTrigger render={<button type="button" aria-label={`Edit Nature of business of ${company}`} title="Change the nature of business"
        className="w-full rounded-md px-2 py-1 text-left hover:bg-muted focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring" />}>
        {shown}
      </PopoverTrigger>
      <PopoverContent align="start" className="w-80">
        {form(
          <div className="flex flex-col gap-3">
            <p className="text-sm font-medium">Nature of business · {company}</p>
            {fields}
            <div className="flex justify-end gap-2">{buttons}</div>
          </div>,
        )}
      </PopoverContent>
    </Popover>
  );
}
