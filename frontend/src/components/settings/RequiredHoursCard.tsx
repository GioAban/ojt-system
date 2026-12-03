import { useCallback, useEffect, useState } from "react";
import { Clock } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { useOnRefresh } from "@/lib/refresh";
import { formatLongDate } from "@/lib/dates";
import { formatHoursValue } from "@/lib/requiredHours";
import { Skeleton } from "@/components/ui/skeleton";

interface RequiredHoursSettings {
  programName: string | null;
  programAbbreviation: string | null;
  programHours: number | null;
  students: number;
  followingProgram: number;
  custom: number;
  withoutHours: number;
  lastProgramChange: { oldHours: number | null; newHours: number | null; studentsUpdated: number; changedAt: string | null } | null;
}

/**
 * Batch 13: Settings → Required hours. Basa lang: ang required hours ng program ay itinatakda ng director (Programs)
 * dahil maaaring iisang program ang ilang coordinator. Dito makikita kung ilan ang sumusunod sa program at ilan ang
 * custom; ang custom ay itinatakda sa Company information o sa Tracking → DTR (marami nang sabay).
 */
export function RequiredHoursCard() {
  const [data, setData] = useState<RequiredHoursSettings | null>(null);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    try {
      setData((await api.get<RequiredHoursSettings>("/coordinator/settings/required-hours")).data);
      setError("");
    } catch (err) {
      setError(getErrorMessage(err, "Couldn't load the required hours."));
    }
  }, []);

  useEffect(() => {
    let cancelled = false;
    api.get<RequiredHoursSettings>("/coordinator/settings/required-hours")
      .then((res) => { if (!cancelled) { setData(res.data); setError(""); } })
      .catch((err) => { if (!cancelled) setError(getErrorMessage(err, "Couldn't load the required hours.")); });
    return () => { cancelled = true; };
  }, []);
  useOnRefresh(load);

  const program = data?.programAbbreviation ? `${data.programName} (${data.programAbbreviation})` : data?.programName;
  const last = data?.lastProgramChange;

  return (
    <section className="mt-6 max-w-2xl rounded-xl border bg-card" aria-labelledby="hours-title">
      <div className="flex items-start gap-3 px-4 py-4 sm:px-5">
        <Clock className="mt-0.5 hidden h-5 w-5 shrink-0 text-primary sm:block" aria-hidden />
        <div className="min-w-0 flex-1">
          <h2 id="hours-title" className="text-base font-semibold">Required hours</h2>
          {error && <p className="mt-1 text-sm text-destructive">{error}</p>}
          {!data && !error && <Skeleton className="mt-2 h-16 w-full" />}
          {data && (
            <>
              <p className="mt-1 text-sm">
                Your program: <span className="font-medium">{program ?? "Not set"}</span> ·{" "}
                <span className="font-medium tabular-nums">{formatHoursValue(data.programHours) ?? "No required hours yet"}</span>
              </p>
              <p className="mt-1 text-sm text-muted-foreground">
                {data.followingProgram} student{data.followingProgram === 1 ? "" : "s"} follow the program
                {data.custom > 0 ? `, ${data.custom} have a custom value` : ""}
                {data.withoutHours > 0 ? `, ${data.withoutHours} have none yet` : ""}.
              </p>
              <p className="mt-2 text-xs text-muted-foreground">
                The director sets the program's required hours on Programs, because several coordinators can share a
                program. New students get it automatically. To give a student a different value, edit Required hours in
                Company information, or select students in Tracking → DTR and use Required hours.
              </p>
              {last && last.changedAt && (
                <p className="mt-2 text-xs text-muted-foreground">
                  Last changed on {formatLongDate(last.changedAt.slice(0, 10))}: {formatHoursValue(last.oldHours) ?? "none"} →{" "}
                  {formatHoursValue(last.newHours)} ({last.studentsUpdated} student{last.studentsUpdated === 1 ? "" : "s"} updated).
                </p>
              )}
            </>
          )}
        </div>
      </div>
    </section>
  );
}
