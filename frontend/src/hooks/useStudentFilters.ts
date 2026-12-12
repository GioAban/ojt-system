import { useMemo, useState } from "react";
import {
  buildStudentFilterOptions,
  filtersActive,
  NO_FILTERS,
  type FilterableStudent,
  type StudentFilterValue,
} from "@/lib/studentFilters";

/**
 * Estado ng filter ng Subject code at Sex at birth para sa isang screen. Naaalala lang habang nasa screen
 * (walang localStorage o URL), at bumabalik sa "All" kapag nagbago ang `scope` (hal. ang semester).
 * Ang mga pagpipilian ay galing sa `students` (lahat ng student ng semester, hindi lang ang nakikita).
 */
export function useStudentFilters(students: readonly FilterableStudent[] | undefined, scope: string) {
  const [filters, setFilters] = useState<StudentFilterValue>(NO_FILTERS);
  const [prevScope, setPrevScope] = useState(scope);
  if (prevScope !== scope) {
    setPrevScope(scope);
    setFilters(NO_FILTERS);
  }
  const options = useMemo(() => buildStudentFilterOptions(students ?? [], filters), [students, filters]);
  return {
    filters,
    setFilters,
    clear: () => setFilters(NO_FILTERS),
    options,
    active: filtersActive(filters),
  };
}

export type StudentFiltersState = ReturnType<typeof useStudentFilters>;
