import { useState, type FormEvent } from "react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import type { Semester } from "@/types/semester";
import {
  OTHER_MAX,
  normalizeName,
  otherNameError,
  parseSemesterName,
  semesterNameFrom,
  TERMS,
  yearError,
  type Term,
} from "@/lib/semesterName";
import { FormField } from "@/components/forms/FormField";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { RequiredMark } from "@/components/ui/label";
import {
  Dialog,
  DialogBody,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";

interface SemesterFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  semester: Semester | null; // null = add, may laman = edit
  onSaved: (message: string) => void;
}

/** Batch 24: may "Other" (sariling pangalan); FormField at error sa ilalim ng bawat field */
export function SemesterFormDialog({
  open,
  onOpenChange,
  semester,
  onSaved,
}: SemesterFormDialogProps) {
  const parsed = parseSemesterName(semester?.semester);

  const [term, setTerm] = useState<Term>(parsed?.term ?? "1st Semester");
  const [otherText, setOtherText] = useState(parsed?.otherText ?? "");
  const [year, setYear] = useState(parsed?.year ?? String(new Date().getFullYear()));
  const [errors, setErrors] = useState<{ other?: string; year?: string }>({});
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);

  const preview = semesterNameFrom(term, otherText, year) ?? "—";

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    const found = {
      other: term === "Other" ? otherNameError(otherText) ?? undefined : undefined,
      year: yearError(year) ?? undefined,
    };
    setErrors(found);
    if (found.other || found.year) return;
    const name = semesterNameFrom(term, otherText, year);
    if (!name) return;

    setSaving(true);
    setError("");
    try {
      if (semester) {
        await api.put(`/semesters/${semester.id}`, { semester: name });
        onSaved(`Semester updated to ${name}.`);
      } else {
        await api.post("/semesters", { semester: name });
        onSaved(`${name} was added.`);
      }
      onOpenChange(false);
    } catch (err) {
      setError(getErrorMessage(err, "Failed to save semester."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent size="xl">
        <form onSubmit={handleSubmit} noValidate className="flex min-h-0 flex-1 flex-col">
          <DialogHeader>
            <DialogTitle>{semester ? "Edit Semester" : "Add Semester"}</DialogTitle>
            <DialogDescription>
              Choose the term (or Other for your own name) and the year the school year starts.
            </DialogDescription>
          </DialogHeader>

          <DialogBody className="flex flex-col gap-4">
            <fieldset className="flex flex-col gap-1.5">
              <legend className="mb-1.5 text-sm font-medium">
                Term
                <RequiredMark />
              </legend>
              <div className="grid grid-cols-2 gap-2 sm:grid-cols-4" role="radiogroup" aria-label="Term">
                {TERMS.map((value) => (
                  <Button
                    key={value}
                    type="button"
                    role="radio"
                    aria-checked={term === value}
                    variant={term === value ? "default" : "outline"}
                    onClick={() => {
                      setTerm(value);
                      setErrors((x) => ({ ...x, other: undefined }));
                    }}
                  >
                    {value}
                  </Button>
                ))}
              </div>
            </fieldset>

            {term === "Other" && (
              <FormField
                id="semester-other"
                label="Semester name"
                required
                error={errors.other}
                hint={`Example: Summer Intensive. Up to ${OTHER_MAX} characters; the school year is added for you.`}
              >
                <Input
                  id="semester-other"
                  maxLength={OTHER_MAX + 10}
                  value={otherText}
                  autoFocus
                  aria-invalid={errors.other ? true : undefined}
                  onChange={(e) => {
                    setOtherText(e.target.value);
                    setErrors((x) => ({ ...x, other: undefined }));
                  }}
                  onBlur={() => setOtherText((t) => normalizeName(t))}
                />
              </FormField>
            )}

            <FormField id="semester-year" label="Start year" required error={errors.year}>
              <Input
                id="semester-year"
                inputMode="numeric"
                maxLength={4}
                value={year}
                aria-invalid={errors.year ? true : undefined}
                onChange={(e) => {
                  setYear(e.target.value.replace(/\D/g, ""));
                  setErrors((x) => ({ ...x, year: undefined }));
                }}
              />
            </FormField>

            <div className="rounded-md border bg-muted/40 px-3 py-2">
              <p className="text-xs text-muted-foreground">Will be saved as</p>
              <p className="text-sm font-medium break-words">{preview}</p>
            </div>

            {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
          </DialogBody>

          <DialogFooter>
            <Button type="button" variant="outline" onClick={() => onOpenChange(false)}>
              Cancel
            </Button>
            <Button type="submit" disabled={saving}>
              {saving ? "Saving..." : semester ? "Save changes" : "Add semester"}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
