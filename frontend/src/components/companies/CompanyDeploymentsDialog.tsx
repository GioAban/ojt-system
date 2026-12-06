import { useEffect, useState } from "react";
import { DepartmentLabel } from "@/components/companies/DepartmentLabel";
import { Link } from "react-router-dom";
import { CalendarRange, Ellipsis, Eye, Plus, UserMinus, Users } from "lucide-react";
import api from "@/lib/api";
import { formatLongDate } from "@/lib/dates";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { cn } from "@/lib/utils";
import type { CompanyDeployments, DeploymentRow } from "@/types/company";
import { DeployStudentDialog } from "@/components/companies/DeployStudentDialog";
import { RemoveFromCompanyDialog, type RemoveTarget } from "@/components/companies/RemoveFromCompanyDialog";
import { StudentSummarySheet } from "@/components/students/StudentSummarySheet";
import { TrainingPeriodDialog } from "@/components/tracking/TrainingPeriodDialog";
import { Button, buttonVariants } from "@/components/ui/button";
import {
  Dialog,
  DialogBody,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Input } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";

interface Props {
  company: { id: number; name: string } | null;
  onClose: () => void;
  /** May binago (deploy, alis, petsa): kunin ulit ang mga bilang ng Companies */
  onChanged: () => void;
}

const STATUS_CHIP: Record<string, string> = {
  deployed: "border-blue-600/30 bg-blue-600/10 text-blue-700 dark:text-blue-400",
  completed: "border-emerald-600/30 bg-emerald-600/10 text-emerald-700 dark:text-emerald-400",
  approved: "border-amber-500/40 bg-amber-500/10 text-amber-700 dark:text-amber-400",
};

function chip(status: string) {
  return STATUS_CHIP[status.trim().toLowerCase()] ?? "border-border bg-muted text-muted-foreground";
}

/** Companies → "N deployed": ang mga student sa company, at ang pag-deploy, pag-alis at petsa ng training */
export function CompanyDeploymentsDialog({ company, onClose, onChanged }: Props) {
  const [data, setData] = useState<CompanyDeployments | null>(null);
  const [error, setError] = useState("");
  const [search, setSearch] = useState("");
  const [deployOpen, setDeployOpen] = useState(false);
  // Batch 17: sarado ang Deploy kapag nagsara o napalitan ang company (hal. ang link na "Edit company")
  const [deployFor, setDeployFor] = useState(company?.id ?? null);
  if ((company?.id ?? null) !== deployFor) {
    setDeployFor(company?.id ?? null);
    setDeployOpen(false);
  }
  const [removing, setRemoving] = useState<RemoveTarget | null>(null);
  const [dates, setDates] = useState<DeploymentRow | null>(null);
  const [viewing, setViewing] = useState<number | null>(null);
  const [showAssigned, setShowAssigned] = useState(false);

  const [reloadKey, setReloadKey] = useState(0);

  useEffect(() => {
    if (!company) return;
    let cancelled = false;
    api
      .get<CompanyDeployments>(`/coordinator/companies/${company.id}/deployments`)
      .then((res) => {
        if (cancelled) return;
        setData(res.data);
        setError("");
      })
      .catch((err) => {
        if (!cancelled) setError(getErrorMessage(err, "Couldn't load the students."));
      });
    return () => {
      cancelled = true;
    };
  }, [company, reloadKey]);

  function changed() {
    setReloadKey((k) => k + 1);
    onChanged();
  }

  const current = data && company && data.companyId === company.id ? data : null;
  const q = search.trim().toLowerCase();
  const match = (r: DeploymentRow) => !q || `${r.name} ${r.studentNumber} ${r.departmentName ?? ""}`.toLowerCase().includes(q);
  const deployed = (current?.deployed ?? []).filter(match);
  const assigned = (current?.assigned ?? []).filter(match);

  function actions(r: DeploymentRow) {
    const completed = r.status.trim().toLowerCase() === "completed";
    return (
      <DropdownMenu>
        <DropdownMenuTrigger className={buttonVariants({ variant: "ghost", size: "icon-sm" })} aria-label={`Actions for ${r.name}`}>
          <Ellipsis className="h-4 w-4" />
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end">
          <DropdownMenuItem className="gap-2" onClick={() => setViewing(r.studentId)}>
            <Eye className="h-4 w-4" /> View student
          </DropdownMenuItem>
          <DropdownMenuItem className="gap-2" onClick={() => setDates(r)}>
            <CalendarRange className="h-4 w-4" /> Edit training dates
          </DropdownMenuItem>
          <DropdownMenuItem
            className="gap-2 text-destructive focus:text-destructive"
            disabled={completed}
            onClick={() => company && setRemoving({ companyId: company.id, companyName: company.name, studentId: r.studentId, name: r.name })}
          >
            <UserMinus className="h-4 w-4" /> {completed ? "Remove (revert Completed first)" : "Remove from company"}
          </DropdownMenuItem>
        </DropdownMenuContent>
      </DropdownMenu>
    );
  }

  function list(rows: DeploymentRow[]) {
    return (
      <>
        {/* Desktop: table */}
        <div className="overflow-x-auto max-md:hidden">
          <table className="w-full text-sm">
            <thead>
              <tr className="border-b text-left text-xs text-muted-foreground">
                <th className="w-8 py-2 pr-2 font-medium">#</th>
                <th className="py-2 pr-2 font-medium">Student ID</th>
                <th className="py-2 pr-2 font-medium">Name</th>
                <th className="py-2 pr-2 font-medium">Department</th>
                <th className="py-2 pr-2 font-medium">Start</th>
                <th className="py-2 pr-2 font-medium">End</th>
                <th className="py-2 pr-2 font-medium">Status</th>
                <th className="w-10 py-2" />
              </tr>
            </thead>
            <tbody>
              {rows.map((r, i) => (
                <tr key={r.studentId} className="border-b last:border-0">
                  <td className="py-2 pr-2 text-muted-foreground">{i + 1}</td>
                  <td className="py-2 pr-2 tabular-nums">{r.studentNumber}</td>
                  <td className="py-2 pr-2">
                    <button type="button" className="text-left font-medium hover:underline" onClick={() => setViewing(r.studentId)}>
                      {r.name}
                    </button>
                  </td>
                  <td className="py-2 pr-2"><DepartmentLabel name={r.departmentName} /></td>
                  <td className="py-2 pr-2 whitespace-nowrap">{r.startDate ? formatLongDate(r.startDate) : "—"}</td>
                  <td className="py-2 pr-2 whitespace-nowrap">{r.endDate ? formatLongDate(r.endDate) : "—"}</td>
                  <td className="py-2 pr-2">
                    <span className={cn("rounded-md border px-1.5 py-0.5 text-xs font-medium", chip(r.status))}>{r.status}</span>
                  </td>
                  <td className="py-1 text-right">{actions(r)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        {/* Phone: cards */}
        <ul className="flex flex-col gap-2 md:hidden">
          {rows.map((r) => (
            <li key={r.studentId} className="flex items-start gap-2 rounded-lg border p-3">
              <div className="min-w-0 flex-1">
                <button type="button" className="text-left text-sm font-medium hover:underline" onClick={() => setViewing(r.studentId)}>
                  {r.name}
                </button>
                <p className="text-xs text-muted-foreground">{r.studentNumber}{r.departmentName ? ` · ${r.departmentName}` : ""}</p>
                {/* Batch 12: magkahiwalay na linya, gaya ng Company information */}
                <dl className="mt-1 grid grid-cols-[auto_1fr] gap-x-3 text-xs">
                  <dt className="text-muted-foreground">Started</dt>
                  <dd>{r.startDate ? formatLongDate(r.startDate) : "Not set"}</dd>
                  <dt className="text-muted-foreground">Ended</dt>
                  <dd>{r.endDate ? formatLongDate(r.endDate) : "Not set"}</dd>
                </dl>
                <span className={cn("mt-1 inline-block rounded-md border px-1.5 py-0.5 text-xs font-medium", chip(r.status))}>{r.status}</span>
              </div>
              {actions(r)}
            </li>
          ))}
        </ul>
      </>
    );
  }

  return (
    <>
      <Dialog open={company !== null} onOpenChange={(o) => !o && onClose()}>
        <DialogContent size="3xl" className="max-sm:h-dvh max-sm:max-h-dvh max-sm:max-w-full max-sm:rounded-none sm:max-w-4xl">
          <DialogHeader>
            <DialogTitle>{company?.name}</DialogTitle>
            <DialogDescription>
              {current ? `${current.deployed.length} deployed (Deployed and Completed students placed here now).` : "Students deployed here."}
            </DialogDescription>
          </DialogHeader>
          <DialogBody className="flex flex-col gap-4">
            <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
              <Button type="button" onClick={() => setDeployOpen(true)} className="sm:order-2">
                <Plus className="h-4 w-4" /> Deploy a student
              </Button>
              <Input placeholder="Search name, Student ID or department" value={search} onChange={(e) => setSearch(e.target.value)}
                className="sm:order-1 sm:max-w-xs" aria-label="Search students" />
              {company && (
                <Link to={`/coordinator/students?tab=company-info&ci_company=${company.id}`}
                  className="text-sm text-primary underline underline-offset-2 sm:order-1 sm:ml-auto sm:mr-2">
                  Open in Company information
                </Link>
              )}
            </div>

            {error && <p className="text-sm text-destructive">{error}</p>}
            {!current && !error && (
              <div className="flex flex-col gap-2" aria-busy="true">
                <Skeleton className="h-9 w-full" />
                <Skeleton className="h-9 w-full" />
                <Skeleton className="h-9 w-full" />
              </div>
            )}
            {current && deployed.length === 0 && (
              <div className="flex flex-col items-center gap-2 rounded-lg border border-dashed px-4 py-8 text-center">
                <Users className="h-6 w-6 text-muted-foreground" />
                <p className="text-sm text-muted-foreground">
                  {q ? "No students match your search." : "No students are deployed here yet."}
                </p>
              </div>
            )}
            {current && deployed.length > 0 && list(deployed)}

            {current && current.assigned.length > 0 && (
              <section className="rounded-lg border bg-muted/30 p-3">
                <button type="button" className="text-sm font-medium" aria-expanded={showAssigned}
                  onClick={() => setShowAssigned((v) => !v)}>
                  {showAssigned ? "▾" : "▸"} Assigned here, not deployed yet ({current.assigned.length})
                </button>
                <p className="text-xs text-muted-foreground">They have this company but aren't counted until they're deployed.</p>
                {showAssigned && <div className="mt-3">{list(assigned)}</div>}
              </section>
            )}
          </DialogBody>
        </DialogContent>
      </Dialog>

      <DeployStudentDialog
        key={`deploy-${company?.id ?? 0}-${deployOpen}`}
        open={deployOpen}
        onOpenChange={setDeployOpen}
        company={company}
        onDone={changed}
      />
      <RemoveFromCompanyDialog target={removing} onClose={() => setRemoving(null)} onDone={changed} />
      <TrainingPeriodDialog
        open={dates !== null}
        onOpenChange={(o) => { if (!o) setDates(null); }}
        studentName={dates?.name ?? "the student"}
        from={dates?.startDate ?? null}
        to={dates?.endDate ?? null}
        onSave={async (from, to, reason) => {
          if (!dates) return;
          try {
            await api.patch(`/coordinator/students/${dates.studentId}/training-period`, { from, to, reason });
            notify.success(`Training dates updated for ${dates.name}.`);
            changed();
          } catch (err) {
            throw new Error(getErrorMessage(err, "Couldn't save the training dates."), { cause: err });
          }
        }}
      />
      <StudentSummarySheet studentId={viewing} onClose={() => setViewing(null)} />
    </>
  );
}
