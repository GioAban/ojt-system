import { useState } from "react";
import { Link } from "react-router-dom";
import { WifiOff } from "lucide-react";
import { useOnRefresh } from "@/lib/refresh";
import { useAnalyticsSection } from "@/lib/analytics";
import type { ActivityData } from "@/types/analytics";
import type { CoordinatorDashboard } from "@/types/dashboard";
import { ActivitySections, GlanceSection } from "@/components/analytics/sections";

/**
 * Lahat ng chart ng Dashboard: ang buod ng semester (status, progress, on time vs late) at ang "Activity this semester"
 * (requirements, DTR, weekly reports, evaluations, company requests, applications, account status). Hiwalay na chunk
 * (lazy, kasama ang Recharts) para mabilis ang unang labas ng Dashboard; parehong chart component ng Analytics.
 */
export default function DashboardActivity({ semesterId, data }: { semesterId: number; data: CoordinatorDashboard }) {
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
      <GlanceSection data={data} />
      <ActivitySections state={state} />
    </section>
  );
}
