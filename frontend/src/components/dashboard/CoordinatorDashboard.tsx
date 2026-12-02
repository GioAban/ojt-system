import { lazy, Suspense, useEffect, useState, type ReactNode } from "react";
import { Link } from "react-router-dom";
import {
  AlertTriangle,
  BadgeCheck,
  Building,
  Building2,
  CalendarClock,
  Clock,
  Gauge,
  Moon,
  RefreshCw,
  UserX,
  Users,
} from "lucide-react";
import { TodoCard } from "@/components/dashboard/TodoCard";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { useSemester } from "@/contexts/semesterContext";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button, buttonVariants } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { ChartCard, KpiCard } from "@/components/charts/ChartCard";
import { Meter } from "@/components/charts/Meter";
import { StudentList } from "@/components/dashboard/StudentList";
import { HIGH_PROGRESS as HIGH, INACTIVE_DAYS, LOW_PROGRESS as LOW } from "@/lib/metrics/constants";
import { formatHours, percentOf } from "@/lib/charts/format";
import type { CoordinatorDashboard as Data } from "@/types/dashboard";
import { cn } from "@/lib/utils";
import { useRefreshKey } from "@/lib/refresh";

/** Mga chart ng gawain ngayong semester: hiwalay na chunk, naglo-load pagkatapos ng unang labas ng Dashboard */
const DashboardActivity = lazy(
  () => import("@/components/dashboard/DashboardActivity"),
);

function ActivitySkeleton() {
  return (
    <div
      className="grid gap-4 md:grid-cols-2 xl:grid-cols-3"
      aria-busy="true"
      aria-label="Loading activity charts"
    >
      {Array.from({ length: 3 }).map((_, i) => (
        <Skeleton key={i} className="h-72 rounded-xl" />
      ))}
    </div>
  );
}

/** Walang laman na section */
function EmptyNote({ children }: { children: ReactNode }) {
  return (
    <p className="flex flex-1 items-center justify-center rounded-lg border border-dashed px-3 py-6 text-center text-sm text-muted-foreground">
      {children}
    </p>
  );
}

interface Result {
  semesterId: number;
  key: string;
  data?: Data;
  error?: string;
  receivedAt: Date;
}

function hours(n: number) {
  return n.toLocaleString(undefined, { maximumFractionDigits: 1 });
}

function sinceLabel(iso: string | null) {
  if (!iso) return "No activity yet";
  const d = new Date(iso);
  const days = Math.floor((Date.now() - d.getTime()) / 86_400_000);
  const date = d.toLocaleDateString(undefined, {
    month: "short",
    day: "numeric",
  });
  return `Last active ${date}${days >= 1 ? ` · ${days} day${days === 1 ? "" : "s"} ago` : ""}`;
}

/** Kulay ng porsiyento: may problema (pula) sa ibaba ng LOW, tapos (berde) mula HIGH; pareho sa chart tokens */
function percentTone(p: number) {
  return p < LOW ? "text-[var(--chart-4)]" : p >= HIGH ? "text-[var(--chart-2)]" : "";
}

export function CoordinatorDashboard() {
  const fullname = localStorage.getItem("fullname");
  const {
    semesterId,
    semester,
    loaded,
    error: semesterError,
    reload: reloadSemesters,
  } = useSemester();
  const [nonce, setNonce] = useState(0);
  const [result, setResult] = useState<Result | null>(null);
  const key = `${semesterId}:${nonce}`;
  // Refresh sa top nav: kinukuha ulit nang hindi binabago ang key (walang skeleton)
  const refreshKey = useRefreshKey();

  // Kumukuha lang kapag binuksan ang page, nagpalit ng semester, o pinindot ang Refresh (walang polling)
  useEffect(() => {
    if (semesterId === null) return;
    let alive = true;
    api
      .get<Data>("/coordinator/dashboard", { params: { semesterId } })
      .then((res) => {
        if (alive)
          setResult({
            semesterId,
            key,
            data: res.data,
            receivedAt: new Date(),
          });
      })
      .catch((err) => {
        if (alive) {
          setResult((prev) => ({
            semesterId,
            key,
            // panatilihin ang lumang laman ng parehong semester habang may error
            data: prev?.semesterId === semesterId ? prev.data : undefined,
            error: getErrorMessage(err, "Couldn't load the dashboard."),
            receivedAt: prev?.receivedAt ?? new Date(),
          }));
        }
      });
    return () => {
      alive = false;
    };
  }, [semesterId, key, refreshKey]);

  const current = result && result.semesterId === semesterId ? result : null;
  const data = current?.data;
  const loading = semesterId !== null && result?.key !== key;
  const error = current?.key === key ? current.error : undefined;
  const refresh = () => setNonce((n) => n + 1);

  return (
    <div className="flex flex-col gap-5">
      {/* Header */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div className="min-w-0">
          <h1 className="break-words text-xl font-bold tracking-tight sm:text-2xl">
            {fullname}!
          </h1>
          <p className="mt-1 flex items-center gap-1.5 text-sm text-muted-foreground">
            <CalendarClock className="h-4 w-4 shrink-0" aria-hidden />
            <span className="min-w-0 truncate">
              {semester
                ? semester.semester
                : loaded
                  ? "No semester selected"
                  : "Loading semester…"}
            </span>
          </p>
        </div>
        {semesterId !== null && (
          <div className="flex items-center gap-2 text-xs text-muted-foreground">
            {data && current && (
              <span aria-live="polite">
                Updated at{" "}
                {current.receivedAt.toLocaleTimeString(undefined, {
                  hour: "numeric",
                  minute: "2-digit",
                })}
              </span>
            )}
            <Button
              type="button"
              variant="outline"
              size="sm"
              onClick={refresh}
              disabled={loading}
            >
              <RefreshCw
                className={cn("h-3.5 w-3.5", loading && "animate-spin")}
              />
              Refresh
            </Button>
          </div>
        )}
      </div>

      {semesterError && (
        <Alert variant="destructive">
          <AlertDescription className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
            {semesterError}
            <Button variant="outline" size="sm" onClick={reloadSemesters}>
              Retry
            </Button>
          </AlertDescription>
        </Alert>
      )}

      {loaded && semesterId === null && !semesterError && (
        <EmptyNote>
          Choose a semester at the top of the page to see its dashboard.
        </EmptyNote>
      )}

      {error && (
        <Alert variant="destructive">
          <AlertDescription className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
            {error}
            <Button variant="outline" size="sm" onClick={refresh}>
              Retry
            </Button>
          </AlertDescription>
        </Alert>
      )}

      {!data && (loading || !loaded) && <DashboardSkeleton />}

      {semesterId !== null && <TodoCard semesterId={semesterId} />}
      {data && <DashboardBody data={data} />}
      {data && semesterId !== null && data.totals.students > 0 && (
        <Suspense fallback={<ActivitySkeleton />}>
          <DashboardActivity semesterId={semesterId} data={data} />
        </Suspense>
      )}
    </div>
  );
}

function DashboardSkeleton() {
  return (
    <div
      className="flex flex-col gap-4"
      aria-busy="true"
      aria-label="Loading dashboard"
    >
      <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
        {Array.from({ length: 3 }).map((_, i) => (
          <Skeleton key={i} className="h-[88px] rounded-xl" />
        ))}
      </div>
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-3">
        {Array.from({ length: 3 }).map((_, i) => (
          <Skeleton key={i} className="h-64 rounded-xl" />
        ))}
      </div>
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <Skeleton className="h-48 rounded-xl" />
        <Skeleton className="h-48 rounded-xl" />
      </div>
    </div>
  );
}

function DashboardBody({ data }: { data: Data }) {
  const { totals, hours: h } = data;
  const noStudents = totals.students === 0;

  return (
    <>
      {/* Mga pangunahing bilang */}
      <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
        <KpiCard metric="totalStudents" icon={Users} value={String(totals.students)} />
        <KpiCard metric="partnerCompanies" icon={Building2} value={String(totals.companies)} />
        <KpiCard metric="departments" icon={Building} value={String(totals.departments)} />
      </div>

      {noStudents ? (
        <div className="flex flex-col items-center gap-3 rounded-xl border border-dashed bg-card px-4 py-14 text-center">
          <Users className="h-8 w-8 text-muted-foreground" aria-hidden />
          <p className="text-sm text-muted-foreground">No students in this semester yet.</p>
          <Link to="/coordinator/students" className={buttonVariants({ variant: "outline", size: "sm" })}>
            Go to Students
          </Link>
        </div>
      ) : (
        <>
          {/* Pinaka-kailangang gawin */}
          <div className="grid grid-cols-1 gap-4 lg:grid-cols-3">
            <ChartCard metric="needsAttention" icon={AlertTriangle} list count={{ value: data.needsAttentionCount, tone: "alert" }}>
              {data.needsAttention.length === 0 ? (
                <EmptyNote>No started student is below {LOW}% right now.</EmptyNote>
              ) : (
                <StudentList
                  rows={data.needsAttention}
                  detail={(r) => r.reasons.join(" · ") || "Low overall progress"}
                  aside={(r) => <span className="font-semibold text-[var(--chart-4)]">{r.overall}%</span>}
                />
              )}
            </ChartCard>

            <ChartCard metric="notYetAssigned" icon={UserX} list count={{ value: data.deployment.unassigned, tone: "alert" }}
              infoDetail={`${data.deployment.assigned} assigned, ${data.deployment.unassigned} not assigned.`}>
              {data.unassigned.length === 0 ? (
                <EmptyNote>Every student has a company and department.</EmptyNote>
              ) : (
                <StudentList rows={data.unassigned} detail={(r) => r.status} aside={() => null} />
              )}
            </ChartCard>

            <ChartCard metric="inactive" icon={Moon} list count={{ value: data.inactiveCount, tone: "alert" }}>
              {data.inactive.length === 0 ? (
                <EmptyNote>Everyone was active in the last {INACTIVE_DAYS} days.</EmptyNote>
              ) : (
                <StudentList rows={data.inactive} detail={(r) => sinceLabel(r.lastActivity)} aside={() => null} />
              )}
            </ChartCard>
          </div>

          {/* Malapit nang matapos, oras at progress */}
          <div className="grid grid-cols-1 gap-4 lg:grid-cols-3">
            <ChartCard metric="almostDone" icon={BadgeCheck} list count={{ value: data.almostDoneCount }}>
              {data.almostDone.length === 0 ? (
                <EmptyNote>No student is at {HIGH}% or above yet.</EmptyNote>
              ) : (
                <StudentList
                  rows={data.almostDone}
                  detail={(r) =>
                    r.remainingHours === null
                      ? "No duration set"
                      : r.remainingHours === 0
                        ? "All hours done"
                        : `${hours(r.remainingHours)} hours left`
                  }
                  aside={(r) => <span className={cn("font-semibold", percentTone(r.overall))}>{r.overall}%</span>}
                />
              )}
            </ChartCard>

            <KpiCard
              metric="hoursRendered"
              icon={Clock}
              value={h.required > 0 ? `${percentOf(h.rendered, h.required)}%` : "–"}
              detail={h.required > 0 ? `${formatHours(h.rendered)} of ${formatHours(h.required)}` : "No training durations set yet"}
              infoDetail={h.studentsWithoutDuration > 0 ? `${h.studentsWithoutDuration} without a training duration.` : undefined}
            >
              <Meter value={h.rendered} max={h.required} label="Hours rendered out of required hours" />
              {h.studentsWithoutDuration > 0 && (
                <p className="rounded-lg bg-muted/60 p-2.5 text-xs text-muted-foreground">
                  <strong className="font-medium text-foreground">{h.studentsWithoutDuration} without a training duration:</strong>{" "}
                  {h.withoutDuration.map((s) => s.name).join("; ")}
                  {h.studentsWithoutDuration > h.withoutDuration.length ? "; …" : ""}
                </p>
              )}
            </KpiCard>

            <KpiCard metric="averageProgress" icon={Gauge} value={`${data.averageProgress}%`}>
              <Meter value={data.averageProgress} max={100} label="Average overall progress" />
            </KpiCard>
          </div>
        </>
      )}
    </>
  );
}
