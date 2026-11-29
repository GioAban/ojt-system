import { useState } from "react";
import { Link } from "react-router-dom";
import { WifiOff } from "lucide-react";
import { useOnRefresh } from "@/lib/refresh";
import { useAnalyticsSection } from "@/lib/analytics";
import type { ActivityData } from "@/types/analytics";
import { ActivitySections } from "@/components/analytics/sections";

/**
 * "Activity this semester" ng Dashboard: ang mga chart ng gawain (requirements, DTR, weekly reports, evaluations,
 * company requests, applications, registrations). Hiwalay na chunk (lazy) para mabilis ang unang labas ng Dashboard;
 * parehong chart component ng Analytics.
 */
export default function DashboardActivity({ semesterId }: { semesterId: number }) {
  const [version, setVersion] = useState(0);
  useOnRefresh(() => setVersion((v) => v + 1));
  const state = useAnalyticsSection<ActivityData>(
    "activity",
    { scope: "semester", schoolYear: null, semesterId, section: null, companyId: null },
    version,
    false,
  );
  return (
    <section aria-labelledby="activity-title" className="mt-2">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 id="activity-title" className="text-lg font-semibold">Activity this semester</h2>
        <Link to="/coordinator/analytics" className="text-sm text-primary underline underline-offset-2">
          All-semester summary in Analytics
        </Link>
      </div>
      {state.cachedAt && (
        <p className="mt-2 flex items-center gap-2 rounded-lg border bg-muted/50 px-3 py-2 text-sm text-muted-foreground">
          <WifiOff className="h-4 w-4 shrink-0" /> Offline, showing saved data from {new Date(state.cachedAt).toLocaleString()}.
        </p>
      )}
      <ActivitySections state={state} />
    </section>
  );
}
