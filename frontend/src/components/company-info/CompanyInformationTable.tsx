import { useState } from "react";
import {
  ArrowDown, ArrowUp, ArrowUpDown, CalendarRange, Download, Ellipsis, Eye, Pencil, Plus, Repeat, Search, UserMinus, WifiOff,
} from "lucide-react";
import { CONTACT_MAX, contactError } from "@/lib/company";
import { formatDeployed, formatLongDate } from "@/lib/dates";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { cn } from "@/lib/utils";
import { useConnection } from "@/offline/connection";
import type { CompanyInfoRow, CompanyInfoStatus } from "@/types/companyInfo";
import { exportCompanyInfo, patchCompany, patchSupervisor, patchTrainingPeriod } from "@/components/company-info/api";
import {
  COMPANY_INFO_COLUMNS, DEFAULT_HIDDEN, PAGE_SIZES, STATUS_OPTIONS, STORAGE_KEY, type CompanyInfoColumnKey,
} from "@/components/company-info/columns";
import { useCompanyInfo, type CompanyInfoFilters } from "@/components/company-info/useCompanyInfo";
import { DataTablePagination } from "@/components/DataTablePagination";
import { DeployStudentDialog } from "@/components/companies/DeployStudentDialog";
import { RemoveFromCompanyDialog, type RemoveTarget } from "@/components/companies/RemoveFromCompanyDialog";
import { StudentSummarySheet } from "@/components/students/StudentSummarySheet";
import { ColumnsMenu, useHiddenColumns } from "@/components/tracking/ColumnsMenu";
import { EditableCell } from "@/components/tracking/EditableCell";
import { TrainingPeriodDialog } from "@/components/tracking/TrainingPeriodDialog";
import { Button, buttonVariants } from "@/components/ui/button";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { Input } from "@/components/ui/input";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { Skeleton } from "@/components/ui/skeleton";

const NUM_W = 48;

function displayName(r: CompanyInfoRow) {
  const mi = r.middleInitial ? ` ${r.middleInitial.replace(/\.?$/, ".")}` : "";
  return `${r.lastname.toUpperCase()}, ${r.firstname}${mi}`;
}

/** "Company – Department" gaya ng listahan; walang department kapag N/A */
function companyLabel(r: CompanyInfoRow) {
  const d = (r.departmentName ?? "").trim();
  return !d || d.toUpperCase() === "N/A" ? r.companyName : `${r.companyName} – ${d}`;
}

export interface CompanyInformationTableProps {
  semesterId: number;
  /** Kung saan ipinapakita: ang salita lang ng walang laman ang nagbabago */
  placement: "students" | "tracking";
  /** Simulang filter (hal. galing sa link ng isang company); puwedeng baguhin ng user */
  initialFilters?: Partial<CompanyInfoFilters>;
  /** Mga column na hindi puwedeng itago (default: Name) */
  lockedColumns?: CompanyInfoColumnKey[];
  /** read = walang pagbabago, deploy o alis */
  mode?: "edit" | "read";
  /** May binago (deploy, alis, petsa): puwedeng kunin ulit ng page ang sarili nitong bilang */
  onChanged?: () => void;
}

/**
 * Company information: ang mga student sa kasalukuyan nilang company. ISANG component para sa Students at Tracking:
 * parehong datos (iisang endpoint, parehong bilang ng Companies "Deployed", Analytics at Dashboard), parehong Advanced
 * settings (iisang susi kada coordinator), parehong Excel. Pahina, pagsasala at ayos sa server; ang filter ay nasa URL.
 */
export function CompanyInformationTable({
  semesterId, placement, initialFilters, lockedColumns = ["name"], mode = "edit", onChanged,
}: CompanyInformationTableProps) {
  const ci = useCompanyInfo(semesterId, initialFilters);
  const { online } = useConnection();
  const editable = mode === "edit" && online;
  const [exporting, setExporting] = useState(false);
  const [viewing, setViewing] = useState<number | null>(null);
  const [dates, setDates] = useState<{ row: CompanyInfoRow; focus: "start" | "end" } | null>(null);
  const [deploy, setDeploy] = useState<{ student: { id: number; name: string } | null } | null>(null);
  const [removing, setRemoving] = useState<RemoveTarget | null>(null);

  const columns = useHiddenColumns(STORAGE_KEY, DEFAULT_HIDDEN);
  const visible = COMPANY_INFO_COLUMNS.filter((c) => lockedColumns.includes(c.key) || !columns.isHidden(c.key));

  function changed() {
    ci.reload();
    onChanged?.();
  }

  function alsoUpdated(affected: number, where: string) {
    if (affected > 1) notify.success(`Saved. Also updated for ${affected - 1} other student(s) in this ${where}.`);
  }

  async function saveCompany(r: CompanyInfoRow, field: "address" | "contactNumber" | "location", value: string) {
    const res = await patchCompany(r.companyId, field, value);
    const saved = res.value ?? "";
    ci.patchRows((x) => x.companyId === r.companyId,
      field === "address" ? { address: saved } : field === "contactNumber" ? { contactNumber: saved } : { location: saved });
    alsoUpdated(res.affected, "company");
  }

  async function saveSupervisor(r: CompanyInfoRow, field: "supervisorName" | "supervisorPosition", value: string) {
    // Galing sa company ang ipinapakitang supervisor: ang immediate supervisor ng company ang binabago
    const toCompany = r.supervisorEditTarget === "company";
    const res = await patchSupervisor({ kind: toCompany ? "company" : "department", id: toCompany ? r.companyId : r.departmentId }, field, value);
    const saved = res.value ?? "";
    ci.patchRows(
      (x) => (toCompany ? x.companyId === r.companyId && x.supervisorEditTarget === "company" : x.departmentId === r.departmentId),
      field === "supervisorName" ? { supervisorName: saved } : { supervisorPosition: saved },
    );
    alsoUpdated(res.affected, toCompany ? "company" : "department");
  }

  async function exportExcel() {
    setExporting(true);
    try {
      await exportCompanyInfo(ci.request, visible.map((c) => c.key));
    } catch (err) {
      notify.error(err instanceof Error ? err.message : "Couldn't download the file.");
    } finally {
      setExporting(false);
    }
  }

  function dateButton(r: CompanyInfoRow, which: "start" | "end", className?: string) {
    const v = which === "start" ? r.startDate : r.endDate;
    const label = which === "start" ? "Date started" : "Date ended";
    const text = v ? formatLongDate(v) : "Not set";
    if (!editable) return <span className={cn("block px-2 py-1", !v && "text-muted-foreground")}>{v ? text : "—"}</span>;
    return (
      <button type="button" onClick={() => setDates({ row: r, focus: which })} aria-label={`${label} for ${displayName(r)}: ${text}. Edit`}
        title={`Edit ${label.toLowerCase()}`}
        className={cn("w-full rounded-md px-2 py-1 text-left hover:bg-muted focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring", className)}>
        {v ? text : <span className="text-muted-foreground">—</span>}
      </button>
    );
  }

  function cell(r: CompanyInfoRow, key: CompanyInfoColumnKey) {
    switch (key) {
      case "studentId": return <span className="block truncate whitespace-nowrap px-2 tabular-nums" title={r.studentNumber}>{r.studentNumber}</span>;
      case "name":
        return (
          <button type="button" onClick={() => setViewing(r.id)} className="px-2 text-left font-medium hover:underline">
            {displayName(r)}
          </button>
        );
      case "code": return <span className="px-2">{r.subjectCode}</span>;
      case "company": return <span className="block px-2">{companyLabel(r)}</span>;
      case "address":
        return editable ? <EditableCell value={r.address} label="Company address" kind="multiline" maxLength={255}
          validate={(v) => (v ? null : "Company address is required.")} onSave={(v) => saveCompany(r, "address", v)} />
          : <span className="block px-2">{r.address ?? "—"}</span>;
      case "contact":
        return editable ? <EditableCell value={r.contactNumber} label="Contact No." kind="tel" maxLength={CONTACT_MAX}
          validate={(v) => contactError(v, true, "Contact number is required.")} onSave={(v) => saveCompany(r, "contactNumber", v)} />
          : <span className="block px-2">{r.contactNumber ?? "—"}</span>;
      case "supervisor":
        return editable ? <EditableCell value={r.supervisorName} label="Supervisor's name" maxLength={255}
          onSave={(v) => saveSupervisor(r, "supervisorName", v)} /> : <span className="block px-2">{r.supervisorName ?? "—"}</span>;
      case "position":
        return editable ? <EditableCell value={r.supervisorPosition} label="Position" maxLength={255}
          onSave={(v) => saveSupervisor(r, "supervisorPosition", v)} /> : <span className="block px-2">{r.supervisorPosition ?? "—"}</span>;
      case "started": return dateButton(r, "start");
      case "ended": return dateButton(r, "end");
      case "location":
        return editable ? <EditableCell value={r.location} label="Location" maxLength={255} onSave={(v) => saveCompany(r, "location", v)} />
          : <span className="block px-2">{r.location ?? "—"}</span>;
      case "department": return <span className="px-2">{r.departmentName ?? "—"}</span>;
      case "status": return <span className="px-2">{r.status}</span>;
      case "year": return <span className="px-2">{r.year ?? "—"}</span>;
      case "deployedOn": return <span className="px-2">{r.deployedAt ? formatDeployed(r.deployedAt) : "—"}</span>;
    }
  }

  function actions(r: CompanyInfoRow) {
    const completed = r.status.trim().toLowerCase() === "completed";
    const name = displayName(r);
    return (
      <DropdownMenu>
        <DropdownMenuTrigger className={buttonVariants({ variant: "ghost", size: "icon-sm" })} aria-label={`Actions for ${name}`}>
          <Ellipsis className="h-4 w-4" />
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end">
          <DropdownMenuItem className="gap-2" onClick={() => setViewing(r.id)}>
            <Eye className="h-4 w-4" /> View student and history
          </DropdownMenuItem>
          {editable && (
            <>
              <DropdownMenuItem className="gap-2" onClick={() => setDates({ row: r, focus: "start" })}>
                <CalendarRange className="h-4 w-4" /> Edit training dates
              </DropdownMenuItem>
              <DropdownMenuItem className="gap-2" disabled={completed} onClick={() => setDeploy({ student: { id: r.id, name } })}>
                <Repeat className="h-4 w-4" /> Change company
              </DropdownMenuItem>
              <DropdownMenuItem className="gap-2 text-destructive focus:text-destructive" disabled={completed}
                onClick={() => setRemoving({ companyId: r.companyId, companyName: r.companyName, studentId: r.id, name })}>
                <UserMinus className="h-4 w-4" /> {completed ? "Remove (revert Completed first)" : "Remove from company"}
              </DropdownMenuItem>
            </>
          )}
        </DropdownMenuContent>
      </DropdownMenu>
    );
  }

  const { data } = ci;
  const filters = data?.filters;
  const departments = (filters?.departments ?? []).filter((d) => !ci.companyId || String(d.companyId) === ci.companyId);
  const rows = data?.rows ?? [];
  const offset = (ci.page - 1) * ci.size;
  const minWidth = NUM_W + visible.reduce((s, c) => s + c.width, 0) + 48;
  const options = COMPANY_INFO_COLUMNS.filter((c) => !lockedColumns.includes(c.key)).map((c) => ({ key: c.key, label: c.label }));

  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-col gap-2 lg:flex-row lg:flex-wrap lg:items-center">
        <div className="relative w-full lg:w-64">
          <Search className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" />
          <Input placeholder="Search name, ID, company…" className="pl-9" value={ci.q} onChange={(e) => ci.setQ(e.target.value)}
            aria-label="Search company information" />
        </div>
        <div className="grid grid-cols-2 gap-2 sm:flex sm:flex-wrap">
          <NativeSelect aria-label="Filter by company" value={ci.companyId} onChange={(e) => ci.setFilter("companyId", e.target.value)}>
            <NativeSelectOption value="">All companies</NativeSelectOption>
            {(filters?.companies ?? []).map((c) => <NativeSelectOption key={c.id} value={String(c.id)}>{c.name}</NativeSelectOption>)}
          </NativeSelect>
          <NativeSelect aria-label="Filter by department" value={ci.departmentId} onChange={(e) => ci.setFilter("departmentId", e.target.value)}>
            <NativeSelectOption value="">All departments</NativeSelectOption>
            {departments.map((d) => <NativeSelectOption key={d.id} value={String(d.id)}>{d.name}</NativeSelectOption>)}
          </NativeSelect>
          <NativeSelect aria-label="Filter by section" value={ci.section} onChange={(e) => ci.setFilter("section", e.target.value)}>
            <NativeSelectOption value="">All sections</NativeSelectOption>
            {(filters?.sections ?? []).map((s) => <NativeSelectOption key={s} value={s}>{s}</NativeSelectOption>)}
          </NativeSelect>
          <NativeSelect aria-label="Filter by status" value={ci.status}
            onChange={(e) => ci.setFilter("status", e.target.value as CompanyInfoStatus)}>
            {STATUS_OPTIONS.map((o) => <NativeSelectOption key={o.value} value={o.value}>{o.label}</NativeSelectOption>)}
          </NativeSelect>
        </div>
        <div className="flex flex-wrap items-center gap-2 lg:ml-auto">
          <ColumnsMenu
            label="Advanced settings"
            options={options}
            hidden={columns.hidden}
            onToggle={columns.toggle}
            onShowAll={columns.showAll}
            onHideAll={() => columns.setHidden(options.map((c) => c.key))}
          />
          <Button type="button" variant="outline" size="sm" disabled={exporting || !online || rows.length === 0}
            title={!online ? "Needs a connection" : "Download the visible columns as Excel"} onClick={() => void exportExcel()}>
            <Download className="h-3.5 w-3.5" /> {exporting ? "Preparing..." : "Excel"}
          </Button>
          {mode === "edit" && (
            <Button type="button" size="sm" disabled={!online} title={!online ? "Needs a connection" : undefined}
              onClick={() => setDeploy({ student: null })}>
              <Plus className="h-3.5 w-3.5" /> Deploy a student
            </Button>
          )}
        </div>
      </div>

      {!online ? (
        <p className="flex items-center gap-2 rounded-lg border bg-muted/50 px-3 py-2 text-sm text-muted-foreground">
          <WifiOff className="h-4 w-4 shrink-0" /> You're offline. Showing the last saved list; changes need a connection.
        </p>
      ) : (
        <p className="text-xs text-muted-foreground">
          Students in their current company. Click Date started or Date ended to edit it; address, contact, supervisor and
          location change the company for everyone placed there.
        </p>
      )}

      {ci.error && <p className="text-sm text-destructive">{ci.error}</p>}

      <div className="isolate rounded-xl border bg-card">
        {ci.loading && !data ? (
          <div className="flex flex-col gap-2 p-4" aria-busy="true">
            {Array.from({ length: 5 }).map((_, i) => <Skeleton key={i} className="h-9 w-full" />)}
          </div>
        ) : rows.length === 0 ? (
          <div className="flex flex-col items-center gap-3 px-4 py-12 text-center">
            <p className="text-sm text-muted-foreground">
              {ci.filtered ? "No students match these filters."
                : placement === "tracking" ? "No students are deployed yet. Deploy them here or from Companies." : "No students are deployed yet."}
            </p>
            {mode === "edit" && online && (
              <Button type="button" variant="outline" size="sm" onClick={() => setDeploy({ student: null })}>
                <Plus className="h-3.5 w-3.5" /> Deploy a student
              </Button>
            )}
          </div>
        ) : (
          <>
            {/* Desktop/tablet: table (#, Student ID, Name ay nakadikit sa kaliwa) */}
            <div className="overflow-x-auto max-md:hidden">
              <table className="w-full table-fixed border-collapse text-sm" style={{ minWidth }}>
                <colgroup>
                  <col style={{ width: NUM_W }} />
                  {visible.map((c) => <col key={c.key} style={{ width: c.width }} />)}
                  <col style={{ width: 48 }} />
                </colgroup>
                <thead>
                  <tr className="border-b text-left text-xs text-muted-foreground">
                    <th scope="col" className="sticky left-0 z-[2] bg-card px-2 py-2 font-medium">#</th>
                    {visible.map((c, i) => {
                      const sticky = (c.key === "studentId" || c.key === "name") && visible.slice(0, i).every((x) => x.key === "studentId" || x.key === "name");
                      const left = NUM_W + visible.slice(0, i).reduce((s, x) => s + x.width, 0);
                      const active = c.sort && ci.sort === c.sort;
                      return (
                        <th key={c.key} scope="col" aria-sort={active ? (ci.dir === "asc" ? "ascending" : "descending") : undefined}
                          className={cn("px-2 py-2 font-medium", sticky && "sticky z-[2] bg-card")} style={sticky ? { left } : undefined}>
                          {c.sort ? (
                            <button type="button" onClick={() => ci.sortBy(c.sort!)} className="inline-flex items-center gap-1 hover:text-foreground">
                              {c.label}
                              {active ? (ci.dir === "asc" ? <ArrowUp className="h-3 w-3" /> : <ArrowDown className="h-3 w-3" />) : <ArrowUpDown className="h-3 w-3 opacity-50" />}
                            </button>
                          ) : (
                            c.label
                          )}
                        </th>
                      );
                    })}
                    <th scope="col" className="px-2 py-2"><span className="sr-only">Actions</span></th>
                  </tr>
                </thead>
                <tbody>
                  {rows.map((r, idx) => (
                    <tr key={r.id} className="border-b align-top last:border-0 hover:bg-muted/30">
                      <td className="sticky left-0 z-[1] bg-card px-2 py-2 text-muted-foreground">{offset + idx + 1}</td>
                      {visible.map((c, i) => {
                        const sticky = (c.key === "studentId" || c.key === "name") && visible.slice(0, i).every((x) => x.key === "studentId" || x.key === "name");
                        const left = NUM_W + visible.slice(0, i).reduce((s, x) => s + x.width, 0);
                        return (
                          <td key={c.key} className={cn("whitespace-normal break-words px-0 py-1", sticky && "sticky z-[1] bg-card")}
                            style={sticky ? { left } : undefined}>
                            {cell(r, c.key)}
                          </td>
                        );
                      })}
                      <td className="px-1 py-1 text-right">{actions(r)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            {/* Phone: card bawat student; ang dalawang petsa ay magkahiwalay na linya */}
            <ul className="flex flex-col divide-y md:hidden">
              {rows.map((r) => (
                <li key={r.id} className="flex items-start gap-2 p-3">
                  <div className="min-w-0 flex-1">
                    <button type="button" onClick={() => setViewing(r.id)} className="text-left text-sm font-medium hover:underline">
                      {displayName(r)}
                    </button>
                    <p className="text-xs text-muted-foreground">{r.studentNumber} · {r.subjectCode}</p>
                    <p className="mt-1 text-sm">{companyLabel(r)}</p>
                    {(r.supervisorName || r.supervisorPosition) && (
                      <p className="text-xs text-muted-foreground">{[r.supervisorName, r.supervisorPosition].filter(Boolean).join(", ")}</p>
                    )}
                    <dl className="mt-1 grid grid-cols-[auto_1fr] items-center gap-x-3 text-xs">
                      {(["start", "end"] as const).map((w) => {
                        const v = w === "start" ? r.startDate : r.endDate;
                        return (
                          <div key={w} className="contents">
                            <dt className="text-muted-foreground">{w === "start" ? "Started" : "Ended"}</dt>
                            <dd>
                              {editable ? (
                                <button type="button" onClick={() => setDates({ row: r, focus: w })}
                                  aria-label={`${w === "start" ? "Date started" : "Date ended"}: ${v ? formatLongDate(v) : "Not set"}. Edit`}
                                  className="inline-flex min-h-11 items-center gap-1.5 text-left text-primary underline-offset-2 hover:underline">
                                  {v ? formatLongDate(v) : "Not set"} <Pencil className="h-3 w-3" aria-hidden />
                                </button>
                              ) : (
                                <span className="inline-flex min-h-8 items-center">{v ? formatLongDate(v) : "Not set"}</span>
                              )}
                            </dd>
                          </div>
                        );
                      })}
                    </dl>
                    {r.location && <p className="text-xs text-muted-foreground">{r.location}</p>}
                  </div>
                  {actions(r)}
                </li>
              ))}
            </ul>
          </>
        )}
        {data && data.total > 0 && (
          <DataTablePagination page={ci.page} pageSize={ci.size} total={data.total} pageSizeOptions={[...PAGE_SIZES]}
            onPageChange={ci.setPage} onPageSizeChange={ci.setSize} />
        )}
      </div>

      <StudentSummarySheet studentId={viewing} onClose={() => setViewing(null)} />
      <TrainingPeriodDialog
        open={dates !== null}
        onOpenChange={(o) => { if (!o) setDates(null); }}
        studentName={dates ? displayName(dates.row) : "the student"}
        from={dates?.row.startDate ?? null}
        to={dates?.row.endDate ?? null}
        focus={dates?.focus}
        onSave={async (from, to, reason) => {
          if (!dates) return;
          const r = dates.row;
          try {
            const res = await patchTrainingPeriod(r.id, from, to, reason);
            ci.patchRows((x) => x.id === r.id, { startDate: res.from, endDate: res.to });
            notify.success(`Training dates updated for ${displayName(r)}.`);
          } catch (err) {
            throw new Error(getErrorMessage(err, "Couldn't save the training dates."), { cause: err });
          }
        }}
      />
      {deploy && (
        <DeployStudentDialog
          open
          onOpenChange={(o) => { if (!o) setDeploy(null); }}
          companies={filters?.companies ?? []}
          student={deploy.student}
          onDone={changed}
        />
      )}
      <RemoveFromCompanyDialog target={removing} onClose={() => setRemoving(null)} onDone={changed} />
    </div>
  );
}
