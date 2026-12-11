import { useState } from "react";
import { AlertCircle, CheckCircle2, TriangleAlert } from "lucide-react";
import { cn } from "@/lib/utils";
import type { CheckedRow, ImportField, ImportRow } from "@/lib/studentImport";
import { FormField } from "@/components/forms/FormField";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { Sheet, SheetContent, SheetDescription, SheetFooter, SheetHeader, SheetTitle } from "@/components/ui/sheet";

/** Isang hakbang sa itaas ng import: ① Choose file ─ ② Match columns ─ ③ Check rows ─ ④ Done */
export function ImportSteps({ step }: { step: 1 | 2 | 3 | 4 }) {
  const steps = ["Choose file", "Match columns", "Check rows", "Done"];
  return (
    <>
      <p className="text-sm font-medium sm:hidden">
        {steps[step - 1]} <span className="font-normal text-muted-foreground">· Step {step} of 4</span>
      </p>
      <ol className="hidden items-center gap-2 text-sm sm:flex" aria-label="Import steps">
        {steps.map((label, i) => (
          <li key={label} className="flex items-center gap-2" aria-current={i + 1 === step ? "step" : undefined}>
            <span className={cn("flex h-6 w-6 items-center justify-center rounded-full border text-xs",
              i + 1 === step ? "border-primary bg-primary text-primary-foreground"
                : i + 1 < step ? "border-primary text-primary" : "text-muted-foreground")}>
              {i + 1}
            </span>
            <span className={i + 1 === step ? "font-medium" : "text-muted-foreground"}>{label}</span>
            {i < steps.length - 1 && <span className="h-px w-6 bg-border" aria-hidden />}
          </li>
        ))}
      </ol>
    </>
  );
}

export function StatusText({ row }: { row: CheckedRow }) {
  if (row.status === "OK") {
    return <span className="inline-flex items-center gap-1 text-emerald-700 dark:text-emerald-400"><CheckCircle2 className="h-3.5 w-3.5" aria-hidden /> OK</span>;
  }
  const Icon = row.status === "ERROR" ? AlertCircle : TriangleAlert;
  return (
    <ul className={cn("flex flex-col gap-0.5", row.status === "ERROR" ? "text-destructive" : "text-amber-700 dark:text-amber-400")}>
      {row.messages.map((m, i) => (
        <li key={i} className="flex items-start gap-1">
          <Icon className="mt-0.5 h-3.5 w-3.5 shrink-0" aria-hidden />
          <span>{m.text}</span>
        </li>
      ))}
    </ul>
  );
}

const FIX_FIELDS: { key: ImportField; label: string; required?: boolean; hint?: string; max: number }[] = [
  { key: "studentNumber", label: "Student ID", required: true, max: 50 },
  { key: "lastname", label: "Last name", required: true, max: 100 },
  { key: "firstname", label: "First name", required: true, max: 100 },
  { key: "middleName", label: "Middle name / MI", max: 100 },
  { key: "course", label: "Course", max: 50, hint: "Leave blank to use your program code, like BSIT." },
  { key: "subjectCode", label: "Subject code", max: 50 },
  { key: "email", label: "Email", max: 255 },
  { key: "contact", label: "Contact", max: 1300, hint: "Separate more than one number with /." },
];

/** Pag-ayos ng isang row (sheet sa phone at desktop); "Save" ay lokal lang, saka "Check again" */
export function ImportFixSheet({ row, checked, classSubjectCode, onClose, onSave }: {
  row: ImportRow | null;
  checked: CheckedRow | undefined;
  /** Batch 16: ang Subject code sa unang hakbang (ginagamit kapag blangko ang sa row) */
  classSubjectCode: string;
  onClose: () => void;
  onSave: (row: ImportRow) => void;
}) {
  const [draft, setDraft] = useState<ImportRow | null>(row);
  const [shownFor, setShownFor] = useState<ImportRow | null>(row);
  if (row !== shownFor) {
    setShownFor(row);
    setDraft(row);
  }
  const errorFor = (key: string) => checked?.messages.find((m) => m.field === key && m.level === "ERROR")?.text;

  return (
    <Sheet open={row !== null} onOpenChange={(open) => !open && onClose()}>
      <SheetContent side="right" className="w-full sm:max-w-md">
        <SheetHeader>
          <SheetTitle>Fix row {row?.line}</SheetTitle>
          <SheetDescription>Your changes are checked again when you save.</SheetDescription>
        </SheetHeader>
        {draft && (
          <form id="import-fix" className="flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto px-4"
            onSubmit={(e) => { e.preventDefault(); onSave(draft); }}>
            {FIX_FIELDS.map((f) => (
              <FormField key={f.key} id={`fix-${f.key}`} label={f.label} required={f.required} error={errorFor(f.key)}
                hint={f.key === "subjectCode" ? `Leave blank to use ${classSubjectCode.toUpperCase() || "the class subject code"}.` : f.hint}>
                <Input id={`fix-${f.key}`} maxLength={f.max} value={draft[f.key]}
                  aria-invalid={Boolean(errorFor(f.key))}
                  onChange={(e) => setDraft({ ...draft, [f.key]: e.target.value })} />
              </FormField>
            ))}
            <FormField id="fix-gender" label="Sex at birth" required error={errorFor("gender")}>
              <NativeSelect id="fix-gender" value={/^f/i.test(draft.gender) ? "Female" : /^m/i.test(draft.gender) ? "Male" : ""}
                onChange={(e) => setDraft({ ...draft, gender: e.target.value })}>
                <NativeSelectOption value="">Choose…</NativeSelectOption>
                <NativeSelectOption value="Male">Male</NativeSelectOption>
                <NativeSelectOption value="Female">Female</NativeSelectOption>
              </NativeSelect>
            </FormField>
            <FormField id="fix-year" label="Year" error={errorFor("year")}>
              <NativeSelect id="fix-year" value={draft.year.replace(/[^1-5]/g, "").slice(0, 1)}
                onChange={(e) => setDraft({ ...draft, year: e.target.value })}>
                <NativeSelectOption value="">—</NativeSelectOption>
                {["1", "2", "3", "4", "5"].map((y) => <NativeSelectOption key={y} value={y}>{y}</NativeSelectOption>)}
              </NativeSelect>
            </FormField>
          </form>
        )}
        <SheetFooter className="border-t">
          <Button type="submit" form="import-fix" size="lg" className="w-full">Save and check again</Button>
          <Button type="button" variant="outline" size="lg" className="w-full" onClick={onClose}>Cancel</Button>
        </SheetFooter>
      </SheetContent>
    </Sheet>
  );
}
