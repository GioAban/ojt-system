import { CalendarDays } from "lucide-react";
import { useSemester } from "@/contexts/semesterContext";
import {
  NativeSelect,
  NativeSelectOptGroup,
  NativeSelectOption,
} from "@/components/ui/native-select";
import { Skeleton } from "@/components/ui/skeleton";
import { switcherGroups } from "@/lib/archivedSemester";

export function SemesterSwitcher() {
  const { semesters, archivedSemesters, semesterId, setSemesterId, loaded, error } = useSemester();

  if (!loaded) return <Skeleton className="h-9 w-32 sm:w-48" />;

  if (error) {
    return (
      <span className="text-xs text-destructive" title={error}>
        Semesters unavailable
      </span>
    );
  }

  if (semesters.length === 0 && archivedSemesters.length === 0) {
    return (
      <span className="text-xs text-muted-foreground">No active semester</span>
    );
  }

  // Batch 24: ang naka-archive ay nasa sariling grupo sa ibaba (nakikita, read-only)
  const groups = switcherGroups(semesters, archivedSemesters);

  return (
    <div className="flex min-w-0 items-center gap-2">
      <CalendarDays className="hidden h-4 w-4 text-muted-foreground sm:block" />
      <NativeSelect
        aria-label="Active semester"
        title="All data on this page is for the selected semester"
        className="max-w-[11rem] sm:max-w-xs"
        value={semesterId === null ? "" : String(semesterId)}
        onChange={(e) => setSemesterId(Number(e.target.value))}
      >
        {groups.active.map((o) => (
          <NativeSelectOption key={o.id} value={String(o.id)}>
            {o.label}
          </NativeSelectOption>
        ))}
        {groups.archived.length > 0 && (
          <NativeSelectOptGroup label="Archived semesters">
            {groups.archived.map((o) => (
              <NativeSelectOption key={o.id} value={String(o.id)}>
                {o.label}
              </NativeSelectOption>
            ))}
          </NativeSelectOptGroup>
        )}
      </NativeSelect>
    </div>
  );
}
