import { Button } from "@/components/ui/button";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { cn } from "@/lib/utils";
import type { StudentFilterOptions, StudentFilterValue } from "@/lib/studentFilters";

interface Props {
  value: StudentFilterValue;
  options: StudentFilterOptions;
  onChange: (next: StudentFilterValue) => void;
  /** Laging nakapatong at buong lapad (hal. sa makitid na listahan sa gilid) */
  stacked?: boolean;
  className?: string;
}

/**
 * Ang dalawang filter (Subject code at Sex at birth), iisa sa lahat ng listahan ng student ng coordinator.
 * Sa phone, nakapatong ang dalawa at buong lapad (walang pa-gilid na scroll).
 */
export function StudentFilterSelects({ value, options, onChange, stacked = false, className }: Props) {
  const selectClass = stacked ? "w-full" : "w-full sm:w-auto";
  return (
    <div className={cn("flex w-full flex-col gap-2", !stacked && "sm:w-auto sm:flex-row sm:items-center", className)}>
      <NativeSelect
        aria-label="Filter by subject code"
        className={selectClass}
        value={value.subject}
        onChange={(e) => onChange({ ...value, subject: e.target.value })}
      >
        {options.subject.map((o) => (
          <NativeSelectOption key={o.value || "all"} value={o.value}>{o.label}</NativeSelectOption>
        ))}
      </NativeSelect>
      <NativeSelect
        aria-label="Filter by sex at birth"
        className={selectClass}
        value={value.sex}
        onChange={(e) => onChange({ ...value, sex: e.target.value })}
      >
        {options.sex.map((o) => (
          <NativeSelectOption key={o.value || "all"} value={o.value}>{o.label}</NativeSelectOption>
        ))}
      </NativeSelect>
    </div>
  );
}

/** Walang tumugma sa mga filter (kasama ang search): mensahe at Clear filters */
export function NoStudentsMatch({ onClear, className }: { onClear: () => void; className?: string }) {
  return (
    <div className={cn("flex flex-col items-center gap-3 py-10 text-center", className)}>
      <p className="text-sm text-muted-foreground">No students match these filters.</p>
      <Button type="button" variant="outline" size="sm" onClick={onClear}>
        Clear filters
      </Button>
    </div>
  );
}
