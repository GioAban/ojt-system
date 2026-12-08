import { useState, type FormEvent } from "react";
import api from "@/lib/api";
import { CREATED_FIX_TEXT } from "@/lib/periodFiles";
import { PeriodFilesSection } from "@/components/requirements/PeriodFilesSection";
import { usePeriodFiles } from "@/hooks/usePeriodFiles";
import { getErrorMessage } from "@/lib/errors";
import { addDays } from "@/lib/dates";
import type { WeeklyColumn } from "@/types/trackingSections";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";

interface AddWeekDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  semesterId: number;
  semesterName: string;
  onAdded: (column: WeeklyColumn) => void;
}

export function AddWeekDialog({
  open,
  onOpenChange,
  semesterId,
  semesterName,
  onAdded,
}: AddWeekDialogProps) {
  const [dateFrom, setDateFrom] = useState("");
  const [dateTo, setDateTo] = useState("");
  const [dueDate, setDueDate] = useState("");
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);
  // Batch 31: opsyonal na mga file para sa mga student; ang nagawa na (kapag pumalya ang file) ay hindi na uulitin
  const files = usePeriodFiles("weekly", null);
  const [created, setCreated] = useState<WeeklyColumn | null>(null);

  function handleFromChange(value: string) {
    setDateFrom(value);
    // Mungkahi: Lunes hanggang Sabado
    if (value && (!dateTo || dateTo < value)) {
      setDateTo(addDays(value, 5));
    }
  }

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();

    if (!dateFrom || !dateTo) {
      setError("Please enter the start and end dates.");
      return;
    }
    if (dateTo < dateFrom) {
      setError("The end date can't be before the start date.");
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
        const res = await api.post<WeeklyColumn>(
          "/coordinator/tracking/weekly/periods",
          {
            semesterId,
            dateFrom,
            dateTo,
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
      const base = getErrorMessage(err, "Failed to add the week.");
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
            <DialogTitle>Add week</DialogTitle>
            <DialogDescription>
              Adds a weekly report period for all of your students in{" "}
              {semesterName}.
            </DialogDescription>
          </DialogHeader>

          <div className="grid gap-4 sm:grid-cols-2">
            <div className="flex flex-col gap-2">
              <Label htmlFor="week-from" required>From</Label>
              <Input
                id="week-from"
                type="date"
                value={dateFrom}
                onChange={(e) => handleFromChange(e.target.value)}
              />
            </div>
            <div className="flex flex-col gap-2">
              <Label htmlFor="week-to" required>To</Label>
              <Input
                id="week-to"
                type="date"
                value={dateTo}
                min={dateFrom || undefined}
                onChange={(e) => setDateTo(e.target.value)}
              />
            </div>
          </div>

          <div className="flex flex-col gap-2">
            <Label htmlFor="week-due">
              Due date <span className="text-muted-foreground">(optional)</span>
            </Label>
            <Input
              id="week-due"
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
              {saving ? "Saving..." : created ? "Save files" : "Add week"}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
