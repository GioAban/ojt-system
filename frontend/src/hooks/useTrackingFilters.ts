import { useMemo, useState } from "react";
import {
  buildTrackingFilterOptions,
  NO_TRACKING_FILTERS,
  trackingFiltersActive,
  type TrackingFilterSource,
  type TrackingFilterValue,
} from "@/lib/trackingFilters";

/**
 * Estado ng mga filter ng Tracking. Naaalala lang habang nasa screen (ang "For checking"/"Invalid" lang ang
 * nasa URL, gaya ng dati), at bumabalik sa "All" kapag nagbago ang `scope` (semester, tab o view).
 * `scope` = null habang wala pang semester: ang unang pagdating nito ay hindi nagre-reset (para sa ?need= ng URL).
 */
export function useTrackingFilters(
  students: readonly TrackingFilterSource[] | undefined,
  scope: string | null,
  initial: TrackingFilterValue = NO_TRACKING_FILTERS,
) {
  const [filters, setFilters] = useState<TrackingFilterValue>(initial);
  const [prevScope, setPrevScope] = useState(scope);
  if (prevScope !== scope) {
    setPrevScope(scope);
    if (prevScope !== null) setFilters(NO_TRACKING_FILTERS);
  }
  const options = useMemo(() => buildTrackingFilterOptions(students ?? [], filters), [students, filters]);
  return {
    filters,
    setFilters,
    clear: () => setFilters(NO_TRACKING_FILTERS),
    options,
    active: trackingFiltersActive(filters),
  };
}

export type TrackingFiltersState = ReturnType<typeof useTrackingFilters>;
