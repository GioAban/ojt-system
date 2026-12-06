import { useCallback, useEffect, useRef, useState } from "react";
import { isPlaceholderDepartment, placementLine } from "@/lib/companyDepartments";
import { Navigate } from "react-router-dom";
import { Building2, CheckCircle2, Lock, MapPin } from "lucide-react";
import api from "@/lib/api";
import { formatDeployed } from "@/lib/dates";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { cn } from "@/lib/utils";
import { ContactText } from "@/components/ContactText";
import type { StudentCompaniesData, StudentCompanyDepartment } from "@/types/studentProfile";
import type { CompanyOverview } from "@/types/companyApplications";
import { DashboardLayout } from "@/components/DashboardLayout";
import { ConfirmDialog } from "@/components/ConfirmDialog";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { StudentSkillsEditor } from "@/components/skills/StudentSkillsEditor";
import { SkillMatches } from "@/components/skills/SkillMatches";
import { SkillChips } from "@/components/skills/SkillChips";
import { skillKey } from "@/lib/skills";
import { useOnRefresh } from "@/lib/refresh";

const PILL: Record<string, string> = {
  pending: "border-amber-500/40 bg-amber-500/10 text-amber-700 dark:text-amber-400",
  approved: "border-emerald-600/30 bg-emerald-600/10 text-emerald-700 dark:text-emerald-400",
  accepted: "border-emerald-600/30 bg-emerald-600/10 text-emerald-700 dark:text-emerald-400",
  declined: "border-destructive/30 bg-destructive/10 text-destructive",
  cancelled: "border-muted-foreground/30 bg-muted text-muted-foreground",
};

const LABEL: Record<string, string> = {
  pending: "Pending",
  approved: "Approved",
  accepted: "Accepted",
  declined: "Declined",
  cancelled: "Cancelled",
};

function Pill({ status }: { status: string }) {
  return (
    <span
      className={cn(
        "inline-flex h-5 items-center rounded-full border px-2 text-xs font-medium",
        PILL[status] ?? PILL.cancelled,
      )}
    >
      {LABEL[status] ?? status}
    </span>
  );
}

export default function StudentCompanies() {
  const [data, setData] = useState<StudentCompaniesData | null>(null);
  const [overview, setOverview] = useState<CompanyOverview | null>(null);
  const [error, setError] = useState("");
  const [assigned, setAssigned] = useState<boolean | null>(null);
  const [applying, setApplying] = useState<{ departmentId: number; label: string; companyOnly?: boolean } | null>(null);
  const [busy, setBusy] = useState(false);
  const [skills, setSkills] = useState<string[] | null>(null);
  const [highlight, setHighlight] = useState<number | null>(null);
  const highlightTimer = useRef<number | undefined>(undefined);

  useEffect(() => () => window.clearTimeout(highlightTimer.current), []);

  const load = useCallback(() => {
    api
      .get<StudentCompaniesData>("/student/companies")
      .then((res) => setData(res.data))
      .catch((err) => setError(getErrorMessage(err, "Couldn't load the companies.")));
    api
      .get<CompanyOverview>("/student/company/overview")
      .then((res) => setOverview(res.data))
      .catch(() => setOverview(null));
    // Ito ang batayan kung may company na: naka-assign na ang department sa student
    api
      .get<{ assigned: boolean }>("/student/company/mine")
      .then((res) => {
        setAssigned(res.data.assigned);
        try {
          localStorage.setItem("has_company", String(res.data.assigned));
        } catch {
          // hindi kritikal
        }
      })
      .catch(() => setAssigned(null));
  }, []);

  useEffect(() => {
    load();
  }, [load]);
  useOnRefresh(load);

  // May company na: wala nang listahan ng ibang company
  if (assigned === true || overview?.deployed) return <Navigate to="/student/company" replace />;

  const pendingDepts = new Set(
    (overview?.applications ?? []).filter((a) => a.status === "pending").map((a) => a.departmentId),
  );
  const pendingCount = pendingDepts.size;
  const maxApps = overview?.maxApplications ?? 3;
  const canApply = !!overview?.canApply;
  const atLimit = pendingCount >= maxApps;

  const applyState = (d: StudentCompanyDepartment): "ok" | "pending" | "blocked" => {
    if (!canApply) return "blocked";
    if (pendingDepts.has(d.id)) return "pending";
    if (atLimit || d.slots - d.filled <= 0) return "blocked";
    return "ok";
  };

  // "View and apply": dalhin sa company sa listahan at i-highlight saglit
  function viewCompany(id: number) {
    const el = document.getElementById(`company-${id}`);
    if (!el) return;
    const reduce = window.matchMedia?.("(prefers-reduced-motion: reduce)").matches;
    el.scrollIntoView({ behavior: reduce ? "auto" : "smooth", block: "start" });
    el.focus({ preventScroll: true });
    setHighlight(id);
    window.clearTimeout(highlightTimer.current);
    highlightTimer.current = window.setTimeout(() => setHighlight(null), 2600);
  }

  const mine = new Set((skills ?? []).map(skillKey));

  async function apply() {
    if (!applying) return;
    setBusy(true);
    try {
      await api.post("/student/company/applications", { departmentId: applying.departmentId });
      notify.success("Application sent. Your coordinator will review it.");
      setApplying(null);
      load();
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't send your application."));
    } finally {
      setBusy(false);
    }
  }

  async function cancel(id: number) {
    try {
      await api.delete(`/student/company/applications/${id}`);
      notify.success("Application cancelled.");
      load();
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't cancel the application."));
    }
  }

  return (
    <DashboardLayout>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold tracking-tight sm:text-2xl">Companies</h1>
          <p className="mb-6 mt-1 text-sm text-muted-foreground">
            Companies and departments where you can do your OJT.
          </p>
        </div>
      </div>

      {error && <p className="text-sm text-destructive">{error}</p>}

      {overview?.deployed && (
        <div className="mb-4 flex items-start gap-3 rounded-xl border border-emerald-600/30 bg-emerald-600/10 p-4 text-sm text-emerald-800 dark:text-emerald-300">
          <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0" />
          <p>
            You're deployed
            {overview.deployedCompany ? (
              <>
                {" "}
                at <strong>{overview.deployedCompany}</strong>
                {overview.deployedDepartment ? ` – ${overview.deployedDepartment}` : ""}
              </>
            ) : null}
            .
            {overview.deployedAt && (
              <span className="mt-0.5 block text-xs">Deployed on {formatDeployed(overview.deployedAt)}</span>
            )}
          </p>
        </div>
      )}

      {data && !data.canApply && !overview?.deployed && (
        <div className="mb-4 flex items-start gap-3 rounded-xl border border-amber-300 bg-amber-50 p-4 text-sm text-amber-900 dark:border-amber-900 dark:bg-amber-950/40 dark:text-amber-200">
          <Lock className="mt-0.5 h-4 w-4 shrink-0" />
          <p>
            You can browse the companies now, but you can only apply once your status is <strong>Approved</strong>. Your
            current status: <strong>{data.status || "For Approval"}</strong>.
          </p>
        </div>
      )}

      {overview && overview.applications.length > 0 && (
        <section className="mb-6">
          <h2 className="mb-2 text-sm font-semibold">My applications</h2>
          <div className="flex flex-col gap-2">
            {overview.applications.map((a) => (
              <div key={a.id} className="rounded-xl border bg-card p-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <p className="text-sm font-medium">
                    {a.companyName}{a.departmentName && <> <span className="text-muted-foreground">·</span> {a.departmentName}</>}
                  </p>
                  <div className="flex items-center gap-2">
                    <Pill status={a.status} />
                    {a.status === "pending" && (
                      <Button type="button" size="sm" variant="ghost" onClick={() => void cancel(a.id)}>
                        Cancel
                      </Button>
                    )}
                  </div>
                </div>
                {a.status === "declined" && a.declineReason && (
                  <p className="mt-2 rounded-md border border-destructive/20 bg-destructive/5 p-2 text-sm">
                    <span className="text-xs text-muted-foreground">Coordinator's note: </span>
                    {a.declineReason}
                  </p>
                )}
              </div>
            ))}
          </div>
        </section>
      )}

      {overview && overview.requests.length > 0 && (
        <section className="mb-6">
          <h2 className="mb-2 text-sm font-semibold">My requests</h2>
          <div className="flex flex-col gap-2">
            {overview.requests.map((r) => (
              <div key={r.departmentId} className="rounded-xl border bg-card p-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <p className="text-sm font-medium">
                    {r.companyName}{r.departmentName && <> <span className="text-muted-foreground">·</span> {r.departmentName}</>}
                  </p>
                  <Pill status={r.status} />
                </div>
                {r.status === "declined" && r.declineReason && (
                  <p className="mt-2 rounded-md border border-destructive/20 bg-destructive/5 p-2 text-sm">
                    <span className="text-xs text-muted-foreground">Coordinator's note: </span>
                    {r.declineReason}
                  </p>
                )}
                {r.status === "approved" && (
                  <p className="mt-1 text-xs text-muted-foreground">It's in the list below now. You can apply to it.</p>
                )}
              </div>
            ))}
          </div>
        </section>
      )}

      {data && !overview?.deployed && (
        <StudentSkillsEditor
          variant="bar"
          className="mb-4"
          title="Your skills"
          description="We use these to suggest companies. Press Enter or a comma after each one."
          endpoint="/student/skills"
          searchUrl="/student/skills/search"
          onSaved={setSkills}
        />
      )}

      {data && skills !== null && !overview?.deployed && data.companies.length > 0 && (
        <SkillMatches
          companies={data.companies}
          skills={skills}
          applyState={applyState}
          onView={viewCompany}
          onApply={(c, d) => setApplying({ departmentId: d.id, label: placementLine(c.name, d.name), companyOnly: isPlaceholderDepartment(d.name) })}
        />
      )}

      {!data && !error && (
        <div className="flex flex-col gap-3">
          {Array.from({ length: 3 }).map((_, i) => (
            <Skeleton key={i} className="h-28 w-full rounded-xl" />
          ))}
        </div>
      )}

      {data && data.companies.length === 0 && (
        <div className="flex flex-col items-center gap-3 rounded-xl border border-dashed py-16 text-center">
          <Building2 className="h-8 w-8 text-muted-foreground" />
          <p className="text-sm text-muted-foreground">Your coordinator hasn't added any company yet.</p>
        </div>
      )}

      {data && data.companies.length > 0 && (
        <div className="flex flex-col gap-4">
          {canApply && atLimit && (
            <p className="text-xs text-muted-foreground">
              You have {maxApps} pending applications. Cancel one to apply to another.
            </p>
          )}
          <h2 className="text-sm font-semibold">All companies</h2>
          {data.companies.map((c) => (
            <div
              key={c.id}
              id={`company-${c.id}`}
              tabIndex={-1}
              className={cn(
                "scroll-mt-20 rounded-xl border bg-card p-4 outline-none transition-shadow duration-500",
                highlight === c.id && "ring-2 ring-primary ring-offset-2 ring-offset-background",
              )}
            >
              <div className="flex flex-wrap items-start justify-between gap-2">
                <p className="font-medium">{c.name}</p>
              </div>
              <div className="mt-1 flex flex-wrap gap-x-4 gap-y-1 text-xs text-muted-foreground">
                <span className="inline-flex items-center gap-1">
                  <MapPin className="h-3 w-3" />
                  {c.address}
                </span>
                <ContactText value={c.contactNumber} className="gap-1" />
              </div>

              {c.skills.length > 0 && (
                <div className="mt-3">
                  <p className="mb-1 text-xs text-muted-foreground">Skills needed</p>
                  {mine.size === 0 ? (
                    <SkillChips skills={c.skills} collapseAfter={6} />
                  ) : (
                    <SkillChips
                      matched={c.skills.filter((s) => mine.has(skillKey(s)))}
                      others={c.skills.filter((s) => !mine.has(skillKey(s)))}
                      collapseAfter={6}
                    />
                  )}
                </div>
              )}

              {/* Batch 17: walang bakanteng slot (o wala pang slots) ang company: malinaw na mensahe, hindi blangko */}
              {c.departments.length === 0 && (
                <p className="mt-3 rounded-lg border px-3 py-2 text-sm text-muted-foreground">
                  This company has no open slots right now.
                </p>
              )}
              <div className="mt-3 grid gap-2 sm:grid-cols-2">
                {c.departments.map((d) => {
                  const companyOnly = isPlaceholderDepartment(d.name);
                  const open = Math.max(0, d.slots - d.filled);
                  const applied = pendingDepts.has(d.id);
                  return (
                    <div
                      key={d.id}
                      // min-w-0: hindi lumalampas sa card ang mahabang pangalan (grid item)
                      className="flex min-w-0 items-center justify-between gap-2 rounded-lg border px-3 py-2 text-sm"
                    >
                      <div className="min-w-0">
                        <p className="break-words">{companyOnly ? "No departments" : d.name}</p>
                        <p
                          className={
                            open > 0
                              ? "text-xs text-emerald-700 dark:text-emerald-400"
                              : "text-xs text-muted-foreground"
                          }
                        >
                          {open > 0 ? `${open} slot${open === 1 ? "" : "s"} open` : "Full"}
                        </p>
                      </div>
                      {canApply &&
                        (applied ? (
                          <span className="shrink-0"><Pill status="pending" /></span>
                        ) : (
                          <Button
                            type="button"
                            size="sm"
                            className="shrink-0"
                            disabled={open === 0 || atLimit}
                            onClick={() =>
                              setApplying({ departmentId: d.id, label: placementLine(c.name, d.name), companyOnly: isPlaceholderDepartment(d.name) })
                            }
                          >
                            Apply
                          </Button>
                        ))}
                    </div>
                  );
                })}
              </div>
            </div>
          ))}
        </div>
      )}

      <ConfirmDialog
        open={applying !== null}
        title={applying?.companyOnly ? "Apply to this company?" : "Apply to this department?"}
        description={`${applying?.label ?? ""}. Your coordinator will review your application. You can have up to ${maxApps} pending applications.`}
        confirmLabel="Apply"
        loading={busy}
        onConfirm={() => void apply()}
        onCancel={() => setApplying(null)}
      />
    </DashboardLayout>
  );
}
