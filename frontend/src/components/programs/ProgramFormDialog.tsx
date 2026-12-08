import { useState, type FormEvent } from "react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import type { College } from "@/types/college";
import type { Program } from "@/types/program";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { FormField } from "@/components/forms/FormField";
import {
  NativeSelect,
  NativeSelectOption,
} from "@/components/ui/native-select";
import {
  Dialog,
  DialogBody,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";

interface ProgramFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  program: Program | null; // null = add, may laman = edit
  colleges: College[];
  onSaved: (message: string) => void;
}

export function ProgramFormDialog({
  open,
  onOpenChange,
  program,
  colleges,
  onSaved,
}: ProgramFormDialogProps) {
  const [collegeId, setCollegeId] = useState(
    program ? String(program.collegeId) : "",
  );
  const [name, setName] = useState(program?.name ?? "");
  const [abbreviation, setAbbreviation] = useState(program?.abbreviation ?? "");
  const [programHead, setProgramHead] = useState(program?.programHead ?? "");
  const [hours, setHours] = useState(
    program ? String(program.trainingDuration) : "300",
  );
  const [error, setError] = useState("");
  // Batch 24: error sa ilalim ng bawat field (FormField), gaya ng ibang form
  const [errors, setErrors] = useState<Record<string, string | undefined>>({});
  const [saving, setSaving] = useState(false);
  /** Batch 13: ilang student ang susunod sa bagong required hours (kumpirmasyon bago i-save) */
  const [impact, setImpact] = useState<{ students: number; custom: number; coordinators: number; hours: number } | null>(null);

  // Active colleges lang, maliban sa kasalukuyang college ng program na ine-edit
  const collegeOptions = colleges.filter(
    (c) => !c.isArchived || c.id === program?.collegeId,
  );

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();

    const hoursNumber = Number(hours);

    const found = {
      collegeId: collegeId ? undefined : "Select a college.",
      name: name.trim() ? undefined : "Enter the program name.",
      abbreviation: abbreviation.trim() ? undefined : "Enter the abbreviation.",
      programHead: programHead.trim() ? undefined : "Enter the program head.",
      hours: !hours || Number.isNaN(hoursNumber) || hoursNumber <= 0 || hoursNumber > 5000
        ? "Use a number from 1 to 5000." : undefined,
    };
    setErrors(found);
    if (Object.values(found).some(Boolean)) return;

    setSaving(true);
    setError("");

    // Batch 13: binago ang required hours ng program: ipakita muna kung ilang student ang susunod dito
    if (program && hoursNumber !== Number(program.trainingDuration) && impact?.hours !== hoursNumber) {
      try {
        const res = await api.post<{ students: number; custom: number; coordinators: number }>(
          `/programs/${program.id}/required-hours/impact`, { hours: hoursNumber });
        setImpact({ ...res.data, hours: hoursNumber });
      } catch (err) {
        setError(getErrorMessage(err, "Couldn't count the students that follow this program."));
      } finally {
        setSaving(false);
      }
      return;
    }

    const payload = {
      collegeId: Number(collegeId),
      name: name.trim(),
      abbreviation: abbreviation.trim(),
      programHead: programHead.trim(),
      trainingDuration: hoursNumber,
    };

    try {
      if (program) {
        const res = await api.put<Program>(`/programs/${program.id}`, payload);
        onSaved(`${res.data.abbreviation} was updated.`);
      } else {
        const res = await api.post<Program>("/programs", payload);
        onSaved(`${res.data.abbreviation} was added.`);
      }
      onOpenChange(false);
    } catch (err) {
      setError(getErrorMessage(err, "Failed to save program."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent size="2xl">
        <form onSubmit={handleSubmit} className="flex min-h-0 flex-1 flex-col">
          <DialogHeader>
            <DialogTitle>
              {program ? "Edit Program" : "Add Program"}
            </DialogTitle>
            <DialogDescription>
              Training hours are each student's required hours. New students get them
              automatically. When you change them, students who follow the program
              default are updated (not students with a custom value set by their
              coordinator), in semesters that are not archived.
            </DialogDescription>
          </DialogHeader>

          <DialogBody className="flex flex-col gap-4">
            <FormField id="program-college" label="College" required error={errors.collegeId}>
              <div className="[&>div]:w-full">
                <NativeSelect
                  id="program-college"
                  aria-invalid={errors.collegeId ? true : undefined}
                  className="w-full"
                  value={collegeId}
                  onChange={(e) => setCollegeId(e.target.value)}
                >
                  <NativeSelectOption value="">Select a college</NativeSelectOption>
                  {collegeOptions.map((c) => (
                    <NativeSelectOption key={c.id} value={String(c.id)}>
                      {c.abbreviation} — {c.name}
                    </NativeSelectOption>
                  ))}
                </NativeSelect>
              </div>
            </FormField>

            <FormField id="program-name" label="Program name" required error={errors.name}>
              <Input
                id="program-name"
                aria-invalid={errors.name ? true : undefined}
                maxLength={255}
                value={name}
                onChange={(e) => setName(e.target.value)}
              />
            </FormField>

            <div className="grid gap-4 sm:grid-cols-2">
              <FormField id="program-abbreviation" label="Abbreviation" required error={errors.abbreviation}>
                <Input
                  id="program-abbreviation"
                  aria-invalid={errors.abbreviation ? true : undefined}
                  maxLength={20}
                  value={abbreviation}
                  onChange={(e) => setAbbreviation(e.target.value.toUpperCase())}
                />
              </FormField>

              <FormField id="program-hours" label="Training hours" required error={errors.hours}>
                <Input
                  id="program-hours"
                  aria-invalid={errors.hours ? true : undefined}
                  inputMode="decimal"
                  value={hours}
                  onChange={(e) =>
                    {
                      setHours(e.target.value.replace(/[^\d.]/g, ""));
                      setImpact(null);
                    }
                  }
                />
              </FormField>
            </div>

            <FormField id="program-head" label="Program head" required error={errors.programHead}>
              <Input
                id="program-head"
                aria-invalid={errors.programHead ? true : undefined}
                maxLength={45}
                value={programHead}
                onChange={(e) => setProgramHead(e.target.value)}
              />
            </FormField>

            {impact && program && (
              <div role="alert" className="rounded-lg border border-[var(--chart-3)]/50 bg-[var(--chart-3)]/10 p-3 text-sm">
                <p className="font-medium">
                  Update {impact.students} student{impact.students === 1 ? "" : "s"} who follow the program default from{" "}
                  {Number(program.trainingDuration)} to {impact.hours} hours?
                </p>
                <p className="mt-1 text-muted-foreground">
                  {impact.custom > 0
                    ? `${impact.custom} student${impact.custom === 1 ? "" : "s"} with a custom value keep${impact.custom === 1 ? "s" : ""} theirs. `
                    : ""}
                  {impact.coordinators > 1 ? `These students belong to ${impact.coordinators} coordinators. ` : ""}
                  Their progress percentages will change. The change is logged.
                </p>
              </div>
            )}

            {error && <p className="text-sm text-destructive">{error}</p>}
          </DialogBody>

          <DialogFooter>
            <Button
              type="button"
              variant="outline"
              onClick={() => onOpenChange(false)}
            >
              Cancel
            </Button>
            <Button type="submit" disabled={saving}>
              {saving ? "Saving..." : impact && program
                ? `Save and update ${impact.students} student${impact.students === 1 ? "" : "s"}`
                : program ? "Save changes" : "Add program"}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
