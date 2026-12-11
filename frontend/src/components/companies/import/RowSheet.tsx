import { useMemo, useState } from "react";
import { Sparkles } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { Sheet, SheetContent, SheetDescription, SheetFooter, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { NATURE_NOT_SPECIFIED, NATURE_OTHER_LABEL } from "@/lib/company";
import {
  FIELD_LABELS, canIncludeDuplicate, clean, moaDate, people, type RowState, type Nature, type ReviewRow,
} from "@/lib/companyImport";
import { StatusChip } from "./parts";

type Fields = Pick<ReviewRow, "name" | "address" | "supervisorName" | "supervisorPosition" | "contactNumber" | "slots"
  | "supervisorContact" | "supervisorEmail" | "natureOther" | "moaStart" | "moaExpiration">;

const TEXT_FIELDS: (keyof Fields)[] = ["name", "address", "supervisorName", "supervisorPosition", "contactNumber", "slots",
  "supervisorContact", "supervisorEmail", "moaStart", "moaExpiration"];

/**
 * Batch 35: pag-edit ng isang row ng company import. Sa phone ay bottom sheet; sa desktop ay sheet sa kanan.
 * Ang mga mensahe ay sinusuri habang nagta-type (preview); ang mabilisang ayos (Split, Use first, Keep as is…) ay nasa
 * ilalim ng mensahe. Walang sine-save sa server dito.
 */
export function RowSheet({ row, side, natures, preview, onSave, onSplit, onClose }: {
  row: ReviewRow;
  side: "bottom" | "right";
  natures: Nature[];
  preview: (r: ReviewRow) => RowState;
  onSave: (r: ReviewRow) => void;
  onSplit: (r: ReviewRow, names: string[]) => void;
  onClose: () => void;
}) {
  const [form, setForm] = useState<ReviewRow>(row);
  const checked = useMemo(() => preview(form), [form, preview]);
  const other = natures.find((n) => n.name.trim().toLowerCase() === "other");
  const isOther = form.natureId != null && form.natureId === other?.id;
  const set = (patch: Partial<ReviewRow>) => setForm((f) => ({ ...f, ...patch }));
  const msg = (field: string) => checked.messages.filter((m) => m.field === field);

  function fixes(code: string) {
    switch (code) {
      case "NAME_TWO": {
        const parts = form.name.split(/\s+\/\s+/).map((p) => p.trim()).filter(Boolean);
        return (
          <>
            <Button type="button" size="sm" variant="outline" onClick={() => onSplit(form, parts)}>Split into {parts.length} rows</Button>
            <Button type="button" size="sm" variant="outline" onClick={() => set({ keepName: true })}>Keep as one name</Button>
          </>
        );
      }
      case "SUPERVISOR_TWO": {
        const names = people(form.supervisorName);
        const positions = people(form.supervisorPosition);
        return names.map((n, i) => (
          <Button key={n} type="button" size="sm" variant="outline"
            onClick={() => set({ supervisorName: n, supervisorPosition: positions.length === names.length ? positions[i] : form.supervisorPosition })}>
            Use {n}
          </Button>
        ));
      }
      case "SUPERVISOR_NOT_PERSON":
        return <Button type="button" size="sm" variant="outline" onClick={() => set({ keepSupervisor: true })}>Keep as is</Button>;
      case "NATURE_UNKNOWN":
        return other && form.natureText.trim() ? (
          <Button type="button" size="sm" variant="outline"
            onClick={() => set({ natureId: other.id, natureOther: form.natureText.trim().slice(0, 100), natureText: "", natureSuggested: false })}>
            Use Other: {form.natureText.trim()}
          </Button>
        ) : null;
      // Batch 37 (c): ang puwedeng ibig sabihin ng 03/04/2026 (o ng 25/12/2026)
      case "MOA_START_AMBIGUOUS": case "MOA_START_FORMAT": case "MOA_END_AMBIGUOUS": case "MOA_END_FORMAT": {
        const field = code.startsWith("MOA_START") ? "moaStart" : "moaExpiration";
        return moaDate(form[field], "").choices.map((iso) => (
          <Button key={iso} type="button" size="sm" variant="outline" onClick={() => set({ [field]: iso })}>Use {iso}</Button>
        ));
      }
      case "DUP_EXISTING": case "DUP_ARCHIVED": case "DUP_FILE":
        return canIncludeDuplicate(checked) ? (
          <Button type="button" size="sm" variant="outline" onClick={() => set({ allowSimilar: true })}>Include anyway</Button>
        ) : null;
      default:
        return null;
    }
  }

  function save() {
    const next = { ...form };
    for (const k of TEXT_FIELDS) next[k] = clean(next[k]);
    onSave(next);
  }

  return (
    <Sheet open onOpenChange={(o) => { if (!o) onClose(); }}>
      <SheetContent side={side}
        className={side === "bottom"
          ? "max-h-[90dvh] gap-0 overflow-y-auto rounded-t-2xl p-0"
          : "w-full gap-0 overflow-y-auto p-0 sm:max-w-md"}>
        <SheetHeader className="border-b p-4">
          <SheetTitle className="pr-8">Edit row {form.line}</SheetTitle>
          <SheetDescription className="flex flex-wrap items-center gap-2">
            <StatusChip status={form.excluded ? "EXCLUDED" : checked.status} />
            <span>Nothing is saved until you import.</span>
          </SheetDescription>
        </SheetHeader>

        <div className="flex flex-col gap-4 p-4">
          {checked.messages.length > 0 && !form.excluded && (
            <ul className="flex flex-col gap-2 rounded-lg border border-amber-500/40 bg-amber-50/60 p-3 text-sm dark:bg-amber-950/40">
              {checked.messages.map((m) => (
                <li key={m.code + m.field} className="flex flex-col gap-1.5">
                  <span>{m.text}</span>
                  <span className="flex flex-wrap gap-2">{fixes(m.code)}</span>
                </li>
              ))}
            </ul>
          )}

          {(["name", "address", "supervisorName", "supervisorPosition"] as const).map((f) => (
            <Labeled key={f} id={`row-${f}`} label={FIELD_LABELS[f]} required={f !== "supervisorPosition"} errors={msg(f).map((m) => m.text)}>
              <Input id={`row-${f}`} value={form[f]} maxLength={1000} aria-invalid={msg(f).length > 0}
                onChange={(e) => set({ [f]: e.target.value, ...(f === "name" ? { keepName: false, allowSimilar: false } : {}),
                  ...(f === "supervisorName" ? { keepSupervisor: false } : {}) })} />
            </Labeled>
          ))}

          <Labeled id="row-nature" label="Nature" errors={msg("nature").map((m) => m.text)}>
            <div className="flex flex-col gap-2">
              <NativeSelect id="row-nature" className="w-full" value={form.natureId == null ? "" : String(form.natureId)}
                onChange={(e) => set({ natureId: e.target.value ? Number(e.target.value) : null, natureSuggested: false, natureText: "" })}>
                <NativeSelectOption value="">{NATURE_NOT_SPECIFIED}</NativeSelectOption>
                {natures.map((n) => <NativeSelectOption key={n.id} value={String(n.id)}>{n.name}</NativeSelectOption>)}
              </NativeSelect>
              {form.natureSuggested && form.natureId != null && (
                <div className="flex flex-wrap items-center gap-2 text-xs text-primary">
                  <Sparkles className="h-3 w-3" aria-hidden /> Suggested. It isn't saved until you confirm it.
                  <Button type="button" size="sm" variant="outline" onClick={() => set({ natureSuggested: false })}>Confirm</Button>
                </div>
              )}
              {form.natureText.trim() && form.natureId == null && (
                <p className="text-xs text-muted-foreground">From the file: “{form.natureText}”</p>
              )}
            </div>
          </Labeled>
          {isOther && (
            <Labeled id="row-natureOther" label={NATURE_OTHER_LABEL} required errors={msg("natureOther").map((m) => m.text)}>
              <Input id="row-natureOther" value={form.natureOther} maxLength={100} placeholder="e.g. Hospitality"
                onChange={(e) => set({ natureOther: e.target.value })} />
            </Labeled>
          )}

          {(["slots", "contactNumber", "supervisorContact", "supervisorEmail"] as const).map((f) => (
            <Labeled key={f} id={`row-${f}`} label={f === "slots" ? "Slots (optional)" : `${FIELD_LABELS[f]} (optional)`}
              errors={msg(f).map((m) => m.text)}>
              <Input id={`row-${f}`} value={form[f]} maxLength={f === "slots" ? 3 : 255} aria-invalid={msg(f).length > 0}
                inputMode={f === "slots" ? "numeric" : f === "supervisorEmail" ? "email" : undefined}
                onChange={(e) => set({ [f]: f === "slots" ? e.target.value.replace(/\D/g, "") : e.target.value })} />
            </Labeled>
          ))}
          {!form.slots.trim() && <p className="-mt-2 text-xs text-muted-foreground">Blank: no slots yet. You can set them later in Edit company.</p>}

          {(["moaStart", "moaExpiration"] as const).map((f) => (
            <Labeled key={f} id={`row-${f}`} label={`${FIELD_LABELS[f]} (optional)`} errors={msg(f).map((m) => m.text)}>
              <Input id={`row-${f}`} value={form[f] ?? ""} maxLength={40} placeholder="2026-10-30" aria-invalid={msg(f).length > 0}
                onChange={(e) => set({ [f]: e.target.value })} />
            </Labeled>
          ))}
        </div>

        <SheetFooter className="sticky bottom-0 flex-row flex-wrap justify-between gap-2 border-t bg-popover p-4 pb-[max(env(safe-area-inset-bottom),1rem)]">
          <Button type="button" variant="ghost" onClick={() => set({ excluded: !form.excluded })}>
            {form.excluded ? "Include" : "Exclude"}
          </Button>
          <div className="flex gap-2">
            <Button type="button" variant="outline" onClick={onClose}>Cancel</Button>
            <Button type="button" onClick={save}>Save</Button>
          </div>
        </SheetFooter>
      </SheetContent>
    </Sheet>
  );
}

function Labeled({ id, label, required, errors, children }: {
  id: string; label: string; required?: boolean; errors: string[]; children: React.ReactNode;
}) {
  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="text-sm font-medium">
        {label}{required && <span className="text-destructive" aria-hidden> *</span>}
      </label>
      {children}
      {/* Ang mensahe ay nasa itaas (kasama ang mabilisang ayos); dito ay pulang gilid lang */}
      {errors.length > 0 && <span className="sr-only">{errors.join(" ")}</span>}
    </div>
  );
}
