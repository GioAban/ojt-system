import { useState, type FormEvent } from "react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import type { College } from "@/types/college";
import type { Program } from "@/types/program";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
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

    if (!collegeId) {
      setError("Please select a college.");
      return;
    }
    if (!name.trim() || !abbreviation.trim() || !programHead.trim()) {
      setError("Please fill in all fields.");
      return;
    }
    if (
      !hours ||
      Number.isNaN(hoursNumber) ||
      hoursNumber <= 0 ||
      hoursNumber > 5000
    ) {
      setError("Training hours must be between 1 and 5000.");
      return;
    }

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
            <div className="flex flex-col gap-2 [&>div]:w-full">
              <Label htmlFor="program-college" required>College</Label>
              <NativeSelect
                id="program-college"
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

            <div className="flex flex-col gap-2">
              <Label htmlFor="program-name" required>Program name</Label>
              <Input
                id="program-name"
                maxLength={255}
                value={name}
                onChange={(e) => setName(e.target.value)}
              />
            </div>

            <div className="grid gap-4 sm:grid-cols-2">
              <div className="flex flex-col gap-2">
                <Label htmlFor="program-abbreviation" required>Abbreviation</Label>
                <Input
                  id="program-abbreviation"
                  maxLength={20}
                  value={abbreviation}
                  onChange={(e) => setAbbreviation(e.target.value.toUpperCase())}
                />
              </div>

              <div className="flex flex-col gap-2">
                <Label htmlFor="program-hours" required>Training hours</Label>
                <Input
                  id="program-hours"
                  inputMode="decimal"
                  value={hours}
                  onChange={(e) =>
                    {
                      setHours(e.target.value.replace(/[^\d.]/g, ""));
                      setImpact(null);
                    }
                  }
                />
              </div>
            </div>

            <div className="flex flex-col gap-2">
              <Label htmlFor="program-head" required>Program head</Label>
              <Input
                id="program-head"
                maxLength={45}
                value={programHead}
                onChange={(e) => setProgramHead(e.target.value)}
              />
            </div>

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
