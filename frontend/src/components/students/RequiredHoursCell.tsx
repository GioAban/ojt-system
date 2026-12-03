import { RotateCcw } from "lucide-react";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { formatHoursValue, requiredHoursError } from "@/lib/requiredHours";
import { EditableCell } from "@/components/tracking/EditableCell";
import { Button } from "@/components/ui/button";

export interface RequiredHours {
  hours: number | null;
  source: "program" | "custom" | null;
  programHours: number | null;
}

/**
 * Batch 13: required hours ng isang student, may marka kung "from program" o "custom". Ang pag-type ng halaga ay
 * custom; ang "Reset to program default" ay ibinabalik sa program. Ang program mismo ay sa director (Programs).
 */
export function RequiredHoursCell({ value, editable, onSave }: {
  value: RequiredHours;
  editable: boolean;
  /** hours = null → ibalik sa program; previous = ang nakita (409 STALE kapag iba na) */
  onSave: (hours: number | null, previous: number | null) => Promise<void>;
}) {
  const badge = value.hours === null ? null : (
    <span className="text-xs text-muted-foreground">{value.source === "custom" ? "custom" : "from program"}</span>
  );
  if (!editable) {
    return (
      <span className="flex flex-col px-2 py-1">
        {formatHoursValue(value.hours) ?? <span className="text-muted-foreground">Not set</span>}
        {badge}
      </span>
    );
  }
  async function reset() {
    try {
      await onSave(null, value.hours);
      notify.success("Back to the program's required hours.");
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't reset the required hours."));
    }
  }
  return (
    <div className="flex flex-col">
      <EditableCell
        field="requiredHours"
        value={value.hours === null ? null : String(value.hours)}
        label="Required hours"
        kind="number"
        placeholder="Not set"
        validate={requiredHoursError}
        display={(v) => (
          <span className="flex flex-col">
            {formatHoursValue(Number(v))}
            {badge}
          </span>
        )}
        note={value.programHours !== null
          ? `A new value is custom for this student. Program default: ${formatHoursValue(value.programHours)}.`
          : "A new value is custom for this student. Your program has no required hours yet."}
        onSave={(v, previous) => onSave(Number(v), previous !== undefined ? (previous === null ? null : Number(previous)) : value.hours)}
      />
      {value.source === "custom" && value.programHours !== null && (
        <Button type="button" variant="ghost" size="sm" className="h-7 justify-start px-2 text-xs" onClick={() => void reset()}>
          <RotateCcw className="h-3 w-3" /> Reset to program default
        </Button>
      )}
    </div>
  );
}
