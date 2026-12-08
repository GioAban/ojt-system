import { useState, type FormEvent } from "react";
import api from "@/lib/api";
import { CREATED_FIX_TEXT } from "@/lib/periodFiles";
import { PeriodFilesSection } from "@/components/requirements/PeriodFilesSection";
import { usePeriodFiles } from "@/hooks/usePeriodFiles";
import { getErrorMessage } from "@/lib/errors";
import type { DtrColumn } from "@/types/trackingSections";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  NativeSelect,
  NativeSelectOption,
} from "@/components/ui/native-select";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";

const MONTHS = [
  "January",
  "February",
  "March",
  "April",
  "May",
  "June",
  "July",
  "August",
  "September",
  "October",
  "November",
  "December",
];

interface AddMonthDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  semesterId: number;
  semesterName: string;
  existingMonths: string[];
  onAdded: (column: DtrColumn) => void;
}

export function AddMonthDialog({
  open,
  onOpenChange,
  semesterId,
  semesterName,
  existingMonths,
  onAdded,
}: AddMonthDialogProps) {
  const [month, setMonth] = useState("");
  const [dueDate, setDueDate] = useState("");
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);
  // Batch 31: opsyonal na mga file para sa mga student; ang nagawa na (kapag pumalya ang file) ay hindi na uulitin
  const files = usePeriodFiles("dtr", null);
  const [created, setCreated] = useState<DtrColumn | null>(null);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();

    if (!month) {
      setError("Please select a month.");
      return;
    }

    const problem = files.problem();
    if (problem) {
      setError(problem);
      return;
    }

    setSaving(true);
    setError("");

    let column = created;
    try {
      if (!column) {
        const res = await api.post<DtrColumn>(
          "/coordinator/tracking/dtr/months",
          {
            semesterId,
            month,
            dueDate: dueDate || null,
          },
        );
        column = res.data;
        setCreated(column);
      }
      await files.save(column.id);
      onAdded(column);
      onOpenChange(false);
    } catch (err) {
      const base = getErrorMessage(err, "Failed to add the month.");
      setError(column ? `${base} ${CREATED_FIX_TEXT}` : base);
    } finally {
      setSaving(false);
    }
  }

  // Batch 31: nagawa na ang period pero hindi natapos ang files: ipakita pa rin ito sa table kapag isinara
  function handleOpenChange(next: boolean) {
    if (!next && created) onAdded(created);
    onOpenChange(next);
  }

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="sm:max-w-md">
        <form onSubmit={handleSubmit} className="flex flex-col gap-4">
          <DialogHeader>
            <DialogTitle>Add month</DialogTitle>
            <DialogDescription>
              Adds a DTR month for all of your students in {semesterName}.
            </DialogDescription>
          </DialogHeader>

          <div className="flex flex-col gap-2 [&>div]:w-full">
            <Label htmlFor="dtr-month" required>Month</Label>
            <NativeSelect
              id="dtr-month"
              className="w-full"
              value={month}
              onChange={(e) => setMonth(e.target.value)}
            >
              <NativeSelectOption value="">Select a month</NativeSelectOption>
              {MONTHS.map((m) => (
                <NativeSelectOption
                  key={m}
                  value={m}
                  disabled={existingMonths.includes(m)}
                >
                  {m}
                  {existingMonths.includes(m) ? " (already added)" : ""}
                </NativeSelectOption>
              ))}
            </NativeSelect>
          </div>

          <div className="flex flex-col gap-2">
            <Label htmlFor="dtr-due">
              Due date <span className="text-muted-foreground">(optional)</span>
            </Label>
            <Input
              id="dtr-due"
              type="date"
              value={dueDate}
              onChange={(e) => setDueDate(e.target.value)}
            />
          </div>

          <PeriodFilesSection state={files} onProblem={setError} disabled={saving} />

          {error && <p className="text-sm text-destructive">{error}</p>}

          <DialogFooter>
            <Button
              type="button"
              variant="outline"
              onClick={() => handleOpenChange(false)}
            >
              Cancel
            </Button>
            <Button type="submit" disabled={saving}>
              {saving ? "Saving..." : created ? "Save files" : "Add month"}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
