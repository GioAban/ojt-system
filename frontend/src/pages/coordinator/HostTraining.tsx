import { useEffect, useMemo, useRef, useState } from "react";
import { isPlaceholderDepartment } from "@/lib/companyDepartments";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import { Building2, Clock, Layers, Plus, Search, Sparkles, Upload, Users } from "lucide-react";
import api from "@/lib/api";
import { NATURE_NOT_SPECIFIED, isApproved, natureLabel } from "@/lib/company";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { cn } from "@/lib/utils";
import { useUrlState } from "@/hooks/useTrackingUrlState";
import { useSemester } from "@/contexts/semesterContext";
import { useSectionData } from "@/hooks/useTracking";
import type {
  CompaniesData,
  CompanyItem,
  DepartmentItem,
} from "@/types/company";
import type { CompanyRequestsData } from "@/types/companyRequest";
import { CountBadge } from "@/components/companies/CountBadge";
import { CompanyDeploymentsDialog } from "@/components/companies/CompanyDeploymentsDialog";
import { MovedHint } from "@/components/company-info/MovedHint";
import { RequestsPanel } from "@/components/companies/RequestsPanel";
import { DashboardLayout } from "@/components/DashboardLayout";
import { PageHeader } from "@/components/PageHeader";
import { ConfirmDialog } from "@/components/ConfirmDialog";
import { DataTablePagination } from "@/components/DataTablePagination";
import { CompanyCard } from "@/components/companies/CompanyCard";
import { setMoaWarningDays } from "@/lib/moa";
import { CompanyFormDialog } from "@/components/companies/CompanyFormDialog";
import { MoaFilesDialog } from "@/components/companies/MoaFilesDialog";
import { SkillsManagerDialog } from "@/components/skills/SkillsManagerDialog";
import { CompanyListing } from "@/components/companies/CompanyListing";
import { DepartmentFormDialog } from "@/components/companies/DepartmentFormDialog";
import { StatCard } from "@/components/companies/parts";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button, buttonVariants } from "@/components/ui/button";
import { OLD_APPLICANTS_TARGET, oldApplicantsTab } from "@/lib/applicationsRemoved";
import { Input } from "@/components/ui/input";
import {
  NativeSelect,
  NativeSelectOption,
} from "@/components/ui/native-select";
import { Skeleton } from "@/components/ui/skeleton";
import { ARCHIVED_TOOLTIP } from "@/lib/archivedSemester";

type Tab = "companies" | "listing" | "requests";
type StatusFilter = "active" | "archived" | "all";

interface ConfirmTarget {
  kind: "company" | "department";
  action: "archive" | "restore";
  id: number;
  label: string;
}

const TABS: { value: Tab; label: string }[] = [
  { value: "companies", label: "Companies" },
  { value: "listing", label: "Company & department list" },
  { value: "requests", label: "Company requests" },
];

const STATUS_OPTIONS: { value: StatusFilter; label: string }[] = [
  { value: "active", label: "Active" },
  { value: "archived", label: "Archived" },
  { value: "all", label: "All" },
];

function companyText(c: CompanyItem) {
  return [
    c.name,
    c.address,
    c.location,
    natureLabel(c.nature),
    c.supervisorName,
    c.contactNumber,
  ]
    .filter(Boolean)
    .join(" ")
    .toLowerCase();
}

function departmentText(d: DepartmentItem) {
  return [d.name, d.supervisorFullname, d.supervisorPosition, d.supervisorEmail]
    .filter(Boolean)
    .join(" ")
    .toLowerCase();
}

export default function HostTraining() {
  // Batch 24: readOnly = naka-archive ang semester
  const { semesterId, semester, loaded, error: semesterError, readOnly } = useSemester();
  const { data, error, loading, reload, refresh } =
    useSectionData<CompaniesData>("/coordinator/companies", semesterId);

  // Batch 14: ang babala ng MOA ng coordinator (iisa sa Companies, listahan at detalye)
  useEffect(() => {
    if (data?.moaWarningDays !== undefined) setMoaWarningDays(data.moaWarningDays);
  }, [data?.moaWarningDays]);

  const requestsSection = useSectionData<CompanyRequestsData>(
    "/coordinator/company-requests",
    semesterId,
  );
  const requestsPending = requestsSection.data?.pendingCount ?? 0;

  // Awtomatikong kunin ang bagong hiling (hal. galing sa link ng company)
  const refreshRequests = useRef(requestsSection.refresh);
  refreshRequests.current = requestsSection.refresh;
  useEffect(() => {
    if (semesterId === null) return;
    const run = () => {
      if (document.visibilityState === "visible")
        void refreshRequests.current();
    };
    const id = window.setInterval(run, 30_000);
    window.addEventListener("focus", run);
    document.addEventListener("visibilitychange", run);
    return () => {
      window.clearInterval(id);
      window.removeEventListener("focus", run);
      document.removeEventListener("visibilitychange", run);
    };
  }, [semesterId]);

  // Batch 12: lumipat ang Company information sa Students at Tracking; ang lumang link ay inililipat doon
  const navigate = useNavigate();
  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    // Batch 19: wala nang Student applicants; ang lumang link ay papunta sa Students (hindi pa naka-place)
    if (oldApplicantsTab(params.get("tab"))) {
      navigate(OLD_APPLICANTS_TARGET, { replace: true });
      return;
    }
    if (params.get("tab") === "company-info") {
      params.set("tab", "company-info");
      navigate(`/coordinator/students?${params.toString()}`, { replace: true });
    }
  }, [navigate]);
  const [tab, setTab] = useState<Tab>(() => {
    try {
      const t = new URLSearchParams(window.location.search).get("tab");
      if (t === "requests") return "requests";
      // Batch 13: may sariling link na ang Company & department list
      if (t === "listing") return "listing";
      return "companies";
    } catch {
      return "companies";
    }
  });
  // Batch 13: ang tab ay nasa link (?tab=listing); ang "cl_" na filter ng listahan ay inaalis kapag umalis sa tab
  const [redirecting] = useState(() => {
    const t = new URLSearchParams(window.location.search).get("tab");
    return t === "company-info" || oldApplicantsTab(t);
  });
  useUrlState(redirecting ? {} : { tab }, { tab: "companies" });
  const [searchParams, setSearchParams] = useSearchParams();
  useEffect(() => {
    if (tab === "listing" || redirecting) return;
    setSearchParams((prev) => {
      const next = new URLSearchParams(prev);
      let changed = false;
      for (const k of [...next.keys()]) {
        if (k.startsWith("cl_")) { next.delete(k); changed = true; }
      }
      return changed ? next : prev;
    }, { replace: true });
  }, [tab, redirecting, setSearchParams]);
  const [search, setSearch] = useState("");
  const [status, setStatus] = useState<StatusFilter>("active");
  const [natureId, setNatureId] = useState("");
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(10);

  const [skillsOpen, setSkillsOpen] = useState(false);
  // Batch 37 (Q8): focusDepartmentId = ang "Edit department" ay bumubukas sa buong Edit company doon
  const [companyForm, setCompanyForm] = useState<{
    company: CompanyItem | null;
    focusDepartmentId?: number | null;
  } | null>(null);
  const [deptForm, setDeptForm] = useState<{
    company: CompanyItem;
    department: DepartmentItem | null;
  } | null>(null);
  const [confirm, setConfirm] = useState<ConfirmTarget | null>(null);
  const [confirming, setConfirming] = useState(false);
  /** Companies → "N deployed" (Batch 11) */
  const [deployedOf, setDeployedOf] = useState<{ id: number; name: string } | null>(null);
  // Batch 17: ?edit=<companyId> (hal. ang link na "Edit company" sa "no free slots") ay nagbubukas ng Edit company,
  // kahit nasa page na ito (isinasara ang ibang bukas na dialog)
  const editParam = searchParams.get("edit");
  const [editHandled, setEditHandled] = useState<string | null>(null);
  const editTarget = editParam && data ? data.companies.find((c) => String(c.id) === editParam) ?? null : null;
  if (editParam && editTarget && editHandled !== editParam) {
    setEditHandled(editParam);
    setDeployedOf(null);
    setTab("companies");
    setCompanyForm({ company: editTarget });
  } else if (!editParam && editHandled !== null) {
    setEditHandled(null);
  }
  useEffect(() => {
    if (!editParam || !data) return;
    if (!data.companies.some((c) => String(c.id) === editParam)) {
      notify.error("That company isn't in this semester. Choose its semester first.");
    }
    setSearchParams((prev) => {
      const next = new URLSearchParams(prev);
      next.delete("edit");
      return next;
    }, { replace: true });
  }, [editParam, data, setSearchParams]);

  // Ang hiling ng students na hindi pa approved ay nasa Requests tab, hindi dito
  const hiddenDepartmentIds = useMemo(
    () =>
      new Set(
        (requestsSection.data?.requests ?? [])
          .filter((r) => r.status !== "approved")
          .map((r) => r.departmentId),
      ),
    [requestsSection.data],
  );
  const companies = useMemo(() => {
    const all = data?.companies ?? [];
    if (hiddenDepartmentIds.size === 0) return all;
    const result: CompanyItem[] = [];
    for (const c of all) {
      const visible = c.departments.filter(
        (d) => !hiddenDepartmentIds.has(d.id),
      );
      // Company na puro hiling pa lang ng student ang laman: nasa Requests tab pa
      if (c.departments.length > 0 && visible.length === 0) continue;
      result.push({ ...c, departments: visible });
    }
    return result;
  }, [data, hiddenDepartmentIds]);
  const natures = data?.natures ?? [];
  // Batch 37 (d): ang Signed MOA (cell, menu at phone card) ay bumubukas lang sa MOA files dialog, hindi sa buong Edit company
  const [moaTarget, setMoaTarget] = useState<{ companyId: number; departmentId: number } | null>(null);
  const moaCompany = moaTarget ? (companies.find((c) => c.id === moaTarget.companyId) ?? null) : null;
  const moaDepartment = moaCompany ? (moaCompany.departments.find((d) => d.id === moaTarget?.departmentId) ?? null) : null;
  const q = search.trim().toLowerCase();

  // ---------- Mga bilang sa taas ----------
  const activeCompanies = companies.filter((c) => !c.archived);
  const activeDepartments = activeCompanies.flatMap((c) =>
    c.departments.filter((d) => !d.archived),
  );
  const totalSlots = activeDepartments.reduce((sum, d) => sum + d.slots, 0);
  // Batch 17: ang nakatagong N/A (company lang) ay hindi department; kasama pa rin ang slots nito sa itaas
  const realDepartmentCount = activeDepartments.filter((d) => !isPlaceholderDepartment(d.name)).length;
  const placed = activeDepartments.reduce((sum, d) => sum + d.filled, 0);
  const pendingCount = requestsPending;

  // ---------- Tab 1: mga company ----------
  const companyList = useMemo(() => {
    return companies.filter((c) => {
      if (status === "active" && c.archived) return false;
      if (status === "archived" && !c.archived) return false;
      // Batch 35: "0" = Not specified (walang nature)
      if (natureId === "0" ? c.natureId != null : natureId && String(c.natureId) !== natureId) return false;
      if (!q) return true;
      return (
        companyText(c).includes(q) ||
        c.departments.some((d) => departmentText(d).includes(q))
      );
    });
  }, [companies, status, natureId, q]);

  const total = companyList.length;
  const totalPages = Math.max(1, Math.ceil(total / pageSize));
  const currentPage = Math.min(page, totalPages);
  const start = (currentPage - 1) * pageSize;
  const companyPage = companyList.slice(start, start + pageSize);

  const filtersActive =
    q !== "" ||
    natureId !== "" ||
    status !== "active";

  function resetFilters() {
    setSearch("");
    setStatus("active");
    setNatureId("");
    setPage(1);
  }

  // ---------- Mga aksyon ----------
  async function toggleApproval(
    company: CompanyItem,
    department: DepartmentItem,
  ) {
    const next = isApproved(department.status) ? "PENDING" : "APPROVED";

    try {
      await api.patch(
        `/coordinator/companies/departments/${department.id}/approval`,
        {
          status: next,
        },
      );
      notify.success(
        `${department.name ?? "Department"} of ${company.name} is now ${
          next === "APPROVED" ? "approved" : "pending"
        }.`,
      );
      await refresh();
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't update the approval."));
    }
  }

  async function handleConfirm() {
    if (!confirm) return;

    const base =
      confirm.kind === "company"
        ? "/coordinator/companies"
        : "/coordinator/companies/departments";

    setConfirming(true);
    try {
      await api.patch(`${base}/${confirm.id}/${confirm.action}`);
      notify.success(
        `${confirm.label} was ${confirm.action === "archive" ? "archived" : "restored"}.`,
      );
      await refresh();
    } catch (err) {
      notify.error(getErrorMessage(err, "Action failed."));
    } finally {
      setConfirming(false);
      setConfirm(null);
    }
  }

  function askCompany(company: CompanyItem) {
    setConfirm({
      kind: "company",
      action: company.archived ? "restore" : "archive",
      id: company.id,
      label: company.name,
    });
  }

  function askDepartment(company: CompanyItem, department: DepartmentItem) {
    setConfirm({
      kind: "department",
      action: department.archived ? "restore" : "archive",
      id: department.id,
      label: `${department.name ?? "Department"} (${company.name})`,
    });
  }

  const confirmCopy = confirm
    ? {
        title: `${confirm.action === "archive" ? "Archive" : "Restore"} this ${confirm.kind}?`,
        description:
          confirm.action === "archive"
            ? `${confirm.label} won't be available when assigning students. This is only allowed when no student is placed in it. You can restore it anytime.`
            : `${confirm.label} will be available again for placing students.`,
        label: confirm.action === "archive" ? "Archive" : "Restore",
      }
    : null;

  const noSemester = loaded && semesterId === null && !semesterError;
  const semesterName = semester?.semester ?? "";

  return (
    <DashboardLayout>
      <PageHeader
        title="Host Training Establishments"
        description={
          semesterName
            ? `Companies and departments where your students train in ${semesterName}.`
            : "Companies and departments where your students train."
        }
        actions={
          <div className="flex flex-wrap gap-2">
            <Button type="button" variant="outline" onClick={() => setSkillsOpen(true)}>
              <Sparkles className="h-4 w-4" />
              Skills
            </Button>
            {/* Batch 35: import ng listahan (CSV o .xlsx), may review bago mag-save */}
            {semesterId === null || readOnly ? (
              <Button type="button" variant="outline" disabled title={readOnly ? ARCHIVED_TOOLTIP : undefined}>
                <Upload className="h-4 w-4" />
                Import
              </Button>
            ) : (
              <Link to="/coordinator/host-training-establishments/import" className={buttonVariants({ variant: "outline" })}>
                <Upload className="h-4 w-4" />
                Import
              </Link>
            )}
            <Button
              type="button"
              disabled={semesterId === null || readOnly}
              title={readOnly ? ARCHIVED_TOOLTIP : undefined}
              onClick={() => setCompanyForm({ company: null })}
            >
              <Plus className="h-4 w-4" />
              Add company
            </Button>
          </div>
        }
      />

      {(semesterError || error) && (
        <Alert variant="destructive" className="mb-4">
          <AlertDescription className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
            {semesterError || error}
            <Button variant="outline" size="sm" onClick={reload}>
              Retry
            </Button>
          </AlertDescription>
        </Alert>
      )}

      {noSemester && (
        <p className="py-16 text-center text-sm text-muted-foreground">
          No active semester found. Ask the director to add one.
        </p>
      )}

      {semesterId !== null && (
        <>
          <div className="mb-6 grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
            <StatCard
              icon={Building2}
              label="Companies"
              value={String(activeCompanies.length)}
            />
            <StatCard
              icon={Layers}
              label="Departments"
              value={String(realDepartmentCount)}
            />
            <StatCard
              icon={Users}
              label="Students placed"
              value={`${placed}/${totalSlots}`}
              hint={
                totalSlots > 0
                  ? `${Math.max(0, totalSlots - placed)} slots open`
                  : undefined
              }
            />
            <StatCard
              icon={Clock}
              label="Pending approval"
              value={String(pendingCount)}
              hint={
                pendingCount > 0
                  ? "See the Company requests tab"
                  : "All reviewed"
              }
              warn={pendingCount > 0}
            />
          </div>

          <MovedHint />

          <nav className="mb-4 flex gap-1 overflow-x-auto overscroll-x-contain border-b" aria-label="Views">
            {TABS.map((t) => (
              <button
                key={t.value}
                type="button"
                onClick={() => {
                  setTab(t.value);
                  setPage(1);
                }}
                className={cn(
                  "-mb-px shrink-0 whitespace-nowrap border-b-2 px-3 py-2.5 text-sm font-medium outline-none sm:px-4 pointer-coarse:py-3 transition-colors focus-visible:ring-2 focus-visible:ring-ring",
                  tab === t.value
                    ? "border-primary text-foreground"
                    : "border-transparent text-muted-foreground hover:text-foreground",
                )}
              >
                {t.label}
                {t.value === "requests" && (
                  <CountBadge count={requestsPending} className="ml-2" />
                )}
              </button>
            ))}
          </nav>

          {tab === "companies" && (
            <>
              <div className="mb-4 flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
                <div className="flex flex-wrap items-center gap-2">
                  <div className="relative w-full sm:w-64">
                    <Search className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" />
                    <Input
                      placeholder="Search company, department, supervisor..."
                      className="pl-9"
                      value={search}
                      onChange={(e) => {
                        setSearch(e.target.value);
                        setPage(1);
                      }}
                    />
                  </div>

                  <NativeSelect
                    aria-label="Filter by nature"
                    value={natureId}
                    onChange={(e) => {
                      setNatureId(e.target.value);
                      setPage(1);
                    }}
                  >
                    <NativeSelectOption value="">
                      All natures
                    </NativeSelectOption>
                    <NativeSelectOption value="0">
                      {NATURE_NOT_SPECIFIED}
                    </NativeSelectOption>
                    {natures.map((n) => (
                      <NativeSelectOption key={n.id} value={String(n.id)}>
                        {n.name}
                      </NativeSelectOption>
                    ))}
                  </NativeSelect>

                </div>

                <div className="flex flex-wrap items-center gap-1">
                  {STATUS_OPTIONS.map((o) => (
                    <Button
                      key={o.value}
                      type="button"
                      size="sm"
                      variant={status === o.value ? "default" : "outline"}
                      onClick={() => {
                        setStatus(o.value);
                        setPage(1);
                      }}
                    >
                      {o.label}
                    </Button>
                  ))}
                </div>
              </div>

              {loading && (
                <div className="flex flex-col gap-2">
                  {Array.from({ length: 4 }).map((_, i) => (
                    <Skeleton key={i} className="h-16 w-full rounded-xl" />
                  ))}
                </div>
              )}

              {!loading && !error && companies.length === 0 && (
                <div className="flex flex-col items-center gap-4 rounded-xl border border-dashed py-20 text-center">
                  <span className="flex h-14 w-14 items-center justify-center rounded-full bg-muted">
                    <Building2 className="h-7 w-7 text-muted-foreground" />
                  </span>
                  <div>
                    <p className="font-medium">
                      No host training establishments yet
                    </p>
                    <p className="mt-1 text-sm text-muted-foreground">
                      Add a company and its departments, then place your
                      students in them.
                    </p>
                  </div>
                  <Button
                    type="button"
                    onClick={() => setCompanyForm({ company: null })}
                  >
                    <Plus className="h-4 w-4" />
                    Add the first company
                  </Button>
                </div>
              )}

              {!loading && !error && companies.length > 0 && total === 0 && (
                <div className="flex flex-col items-center gap-3 rounded-xl border border-dashed py-16 text-center">
                  <p className="text-sm text-muted-foreground">
                    Nothing matches your filters.
                  </p>
                  {filtersActive && (
                    <Button
                      type="button"
                      variant="outline"
                      size="sm"
                      onClick={resetFilters}
                    >
                      Reset filters
                    </Button>
                  )}
                </div>
              )}

              {!loading && total > 0 && tab === "companies" && (
                <>
                  <div className="flex flex-col gap-3">
                    {companyPage.map((c) => (
                      <CompanyCard
                        key={c.id}
                        company={c}
                        onEditCompany={() => setCompanyForm({ company: c })}
                        onArchiveCompany={() => askCompany(c)}
                        onAddDepartment={() =>
                          setDeptForm({ company: c, department: null })
                        }
                        onEditDepartment={(d) =>
                          setCompanyForm({ company: c, focusDepartmentId: d.id })
                        }
                        onToggleApproval={(d) => void toggleApproval(c, d)}
                        onArchiveDepartment={(d) => askDepartment(c, d)}
                        onShowDeployed={() => setDeployedOf({ id: c.id, name: c.name })}
                      />
                    ))}
                  </div>

                  <div className="mt-3 rounded-xl border bg-card">
                    <DataTablePagination
                      page={currentPage}
                      pageSize={pageSize}
                      total={total}
                      pageSizeOptions={[5, 10, 20]}
                      onPageChange={setPage}
                      onPageSizeChange={(size) => {
                        setPageSize(size);
                        setPage(1);
                      }}
                    />
                  </div>
                </>
              )}

            </>
          )}

          {/* Batch 13: sariling filter, ayos, pangkat at pahina sa server; bawat field ay sariling column */}
          {tab === "listing" && semesterId !== null && (
            <CompanyListing
              semesterId={semesterId}
              companies={companies}
              version={data}
              onAddCompany={() => setCompanyForm({ company: null })}
              onEditCompany={(c) => setCompanyForm({ company: c })}
              onArchiveCompany={askCompany}
              onAddDepartment={(c) => setDeptForm({ company: c, department: null })}
              onEditDepartment={(c, d) => setCompanyForm({ company: c, focusDepartmentId: d.id })}
              onToggleApproval={(c, d) => void toggleApproval(c, d)}
              onArchiveDepartment={askDepartment}
              onManageMoa={(c, d) => setMoaTarget({ companyId: c.id, departmentId: d.id })}
              onShowDeployed={(c) => setDeployedOf({ id: c.id, name: c.name })}
              onChanged={() => void refresh()}
            />
          )}

          {tab === "requests" && (
            <RequestsPanel
              data={requestsSection.data}
              loading={requestsSection.loading}
              semesterId={semesterId}
              onChanged={async () => {
                await Promise.all([requestsSection.refresh(), refresh()]);
              }}
            />
          )}
        </>
      )}

      {companyForm && semesterId !== null && (
        <CompanyFormDialog
          key={`${companyForm.company?.id ?? "new"}-${companyForm.focusDepartmentId ?? ""}`}
          open
          onOpenChange={(open) => {
            if (!open) setCompanyForm(null);
          }}
          company={companyForm.company}
          natures={natures}
          semesterId={semesterId}
          semesterName={semesterName}
          focusDepartmentId={companyForm.focusDepartmentId ?? null}
          readOnly={readOnly}
          moaWarningDays={data?.moaWarningDays}
          onArchiveCompany={askCompany}
          onFilesChanged={() => void refresh()}
          onSaved={(message) => {
            notify.success(message);
            void refresh();
          }}
        />
      )}

      {deptForm && (
        <DepartmentFormDialog
          key={`${deptForm.company.id}-${deptForm.department?.id ?? "new"}`}
          open
          onOpenChange={(open) => {
            if (!open) setDeptForm(null);
          }}
          companyId={deptForm.company.id}
          companyName={deptForm.company.name}
          department={deptForm.department}
          onSaved={(message) => {
            notify.success(message);
            void refresh();
          }}
        />
      )}

      {moaCompany && moaDepartment && (
        <MoaFilesDialog
          key={moaDepartment.id}
          open
          onOpenChange={(open) => {
            if (!open) setMoaTarget(null);
          }}
          companyName={moaCompany.name}
          department={moaDepartment}
          readOnly={readOnly || moaCompany.archived || moaDepartment.archived}
          onChanged={refresh}
        />
      )}

      <ConfirmDialog
        open={confirm !== null}
        title={confirmCopy?.title ?? ""}
        description={confirmCopy?.description ?? ""}
        confirmLabel={confirmCopy?.label ?? ""}
        loading={confirming}
        onConfirm={() => void handleConfirm()}
        onCancel={() => setConfirm(null)}
      />
      <SkillsManagerDialog open={skillsOpen} onOpenChange={setSkillsOpen} />
      <CompanyDeploymentsDialog company={deployedOf} onClose={() => setDeployedOf(null)} onChanged={() => void refresh()} />
    </DashboardLayout>
  );
}
