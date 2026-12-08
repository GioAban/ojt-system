import { Fragment, useState } from "react";
import { NO_DEPARTMENT_YET } from "@/lib/companyDepartments";
import { DepartmentLabel } from "@/components/companies/DepartmentLabel";
import { Link } from "react-router-dom";
import {
  CalendarRange, Ellipsis, Eye, Info, Layers, Pencil, Plus, Repeat, Search, UserMinus, WifiOff,
} from "lucide-react";
import { CONTACT_MAX, companyContactError } from "@/lib/company";
import { formatDeployed, formatLongDate } from "@/lib/dates";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { cn } from "@/lib/utils";
import { useConnection } from "@/offline/connection";
import type { CompanyInfoRow, CompanyInfoStatus } from "@/types/companyInfo";
import {
  exportCompanyInfo, patchCompany, patchCompanyAddress, patchRequiredHours, patchSupervisor, patchTrainingPeriod,
} from "@/components/company-info/api";
import { AddressCell } from "@/components/address/AddressCell";
import type { AddressInput } from "@/lib/address";
import { ariaSort } from "@/hooks/useTableView";
import { ExportMenu } from "@/components/table/ExportMenu";
import { GroupHeader } from "@/components/table/GroupHeader";
import { SortHeader } from "@/components/table/SortHeader";
import { TableSettings } from "@/components/table/TableSettings";
import { RequiredHoursCell } from "@/components/students/RequiredHoursCell";
import { formatHoursValue } from "@/lib/requiredHours";
import {
  COMPANY_INFO_COLUMNS, DEFAULT_HIDDEN, PAGE_SIZES, REVEAL_DEPARTMENT, STATUS_OPTIONS, STORAGE_KEY, type CompanyInfoColumnKey,
} from "@/components/company-info/columns";
import { departmentFilterLabel } from "@/lib/companyInfoView";
import { useCompanyInfo, type CompanyInfoFilters } from "@/components/company-info/useCompanyInfo";
import { DataTablePagination } from "@/components/DataTablePagination";
import { DeployStudentDialog } from "@/components/companies/DeployStudentDialog";
import { RemoveFromCompanyDialog, type RemoveTarget } from "@/components/companies/RemoveFromCompanyDialog";
import { StudentSummarySheet } from "@/components/students/StudentSummarySheet";
import { useHiddenColumns } from "@/components/tracking/ColumnsMenu";
import { EditableCell } from "@/components/tracking/EditableCell";
import { TrainingPeriodDialog } from "@/components/tracking/TrainingPeriodDialog";
import { Button, buttonVariants } from "@/components/ui/button";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { Input } from "@/components/ui/input";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { Skeleton } from "@/components/ui/skeleton";
import { NotRegisteredMark } from "@/components/tracking/StudentColumns";

const NUM_W = 48;

function displayName(r: CompanyInfoRow) {
  const mi = r.middleInitial ? ` ${r.middleInitial.replace(/\.?$/, ".")}` : "";
  return `${r.lastname.toUpperCase()}, ${r.firstname}${mi}`;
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
  const [viewing, setViewing] = useState<number | null>(null);
  const [dates, setDates] = useState<{ row: CompanyInfoRow; focus: "start" | "end" } | null>(null);
  const [deploy, setDeploy] = useState<{
    student: { id: number; name: string } | null;
    /** Batch 17: "Assign a department" sa parehong company */
    company?: { id: number; name: string };
  } | null>(null);
  const [removing, setRemoving] = useState<RemoveTarget | null>(null);

  const columns = useHiddenColumns(STORAGE_KEY, DEFAULT_HIDDEN, REVEAL_DEPARTMENT);
  const visible = COMPANY_INFO_COLUMNS.filter((c) => lockedColumns.includes(c.key) || !columns.isHidden(c.key));

  function changed() {
    ci.reload();
    onChanged?.();
  }

  function alsoUpdated(affected: number, where: string) {
    if (affected > 1) notify.success(`Saved. Also updated for ${affected - 1} other student(s) in this ${where}.`);
  }

  async function saveCompany(r: CompanyInfoRow, field: "address" | "contactNumber" | "location", value: string,
    previous?: string | null) {
    const seen = previous !== undefined ? previous
      : field === "address" ? r.address : field === "contactNumber" ? r.contactNumber : r.location;
    const res = await patchCompany(r.companyId, field, value, seen);
    const saved = res.value ?? "";
    ci.patchRows((x) => x.companyId === r.companyId,
      field === "address" ? { address: saved } : field === "contactNumber" ? { contactNumber: saved } : { location: saved });
    alsoUpdated(res.affected, "company");
  }

  async function saveCompanyAddress(r: CompanyInfoRow,
    payload: { address: string | null; addressParts: AddressInput | null; previous: string }) {
    const res = await patchCompanyAddress(r.companyId, payload);
    ci.patchRows((x) => x.companyId === r.companyId,
      { address: res.value, location: res.location, addressParts: res.addressParts });
    notify.success("Company address saved.");
    alsoUpdated(res.affected, "company");
  }

  async function saveSupervisor(r: CompanyInfoRow, field: "supervisorName" | "supervisorPosition", value: string,
    previous?: string | null) {
    // Galing sa company ang ipinapakitang supervisor: ang immediate supervisor ng company ang binabago
    const toCompany = r.supervisorEditTarget === "company";
    const seen = previous !== undefined ? previous : field === "supervisorName" ? r.supervisorName : r.supervisorPosition;
    const res = await patchSupervisor({ kind: toCompany ? "company" : "department", id: toCompany ? r.companyId : r.departmentId },
      field, value, seen);
    const saved = res.value ?? "";
    ci.patchRows(
      (x) => (toCompany ? x.companyId === r.companyId && x.supervisorEditTarget === "company" : x.departmentId === r.departmentId),
      field === "supervisorName" ? { supervisorName: saved } : { supervisorPosition: saved },
    );
    alsoUpdated(res.affected, toCompany ? "company" : "department");
  }

  /** Batch 13: required hours ng isang student (custom, o null = ibalik sa program) */
  async function saveRequiredHours(r: CompanyInfoRow, hours: number | null, previous: number | null) {
    const res = await patchRequiredHours(r.id, hours, previous);
    ci.patchRows((x) => x.id === r.id, { requiredHours: res.hours, requiredSource: res.source, programHours: res.programHours });
    onChanged?.();
  }

  /** % ng required hours, hanggang 100 (gaya ng Dashboard: Checked na oras lang) */
  function progressOf(r: CompanyInfoRow) {
    if (!r.requiredHours || r.requiredHours <= 0) return null;
    return Math.round((Math.min(r.renderedHours, r.requiredHours) / r.requiredHours) * 100);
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
          <span className="flex items-center gap-1 px-2">
            {r.accountState === "NOT_REGISTERED" && <NotRegisteredMark />}
            <button type="button" onClick={() => setViewing(r.id)} className="text-left font-medium hover:underline">
              {displayName(r)}
            </button>
          </span>
        );
      case "code": return <span className="px-2">{r.subjectCode}</span>;
      case "ojtSubjectCode": return <span className="px-2">{r.ojtSubjectCode || "—"}</span>;
      // Batch 18: company lang; ang department ay nasa sariling column
      case "company": return <span className="block px-2">{r.companyName}</span>;
      case "address":
        // Batch 29: address form sa dialog (bahagi-bahagi, o ang buong tinype)
        return editable ? <AddressCell address={r.address} parts={r.addressParts} label="Company address"
          dialogTitle={`Address of ${r.companyName}`}
          description="Applies to every student placed at this company."
          onSave={(payload) => saveCompanyAddress(r, payload)} />
          : <span className="block px-2">{r.address ?? "—"}</span>;
      case "contact":
        return editable ? <EditableCell field="contact" value={r.contactNumber} label="Contact No." kind="tel" maxLength={CONTACT_MAX}
          validate={companyContactError} onSave={(v, p) => saveCompany(r, "contactNumber", v, p)}
          onTakeTheirs={(t) => ci.patchRows((x) => x.companyId === r.companyId, { contactNumber: t })} />
          : <span className="block px-2">{r.contactNumber ?? "—"}</span>;
      case "supervisor":
        return editable ? <EditableCell field="supervisor" value={r.supervisorName} label="Supervisor's name" maxLength={255}
          onSave={(v, p) => saveSupervisor(r, "supervisorName", v, p)} /> : <span className="block px-2">{r.supervisorName ?? "—"}</span>;
      case "position":
        return editable ? <EditableCell field="position" value={r.supervisorPosition} label="Position" maxLength={255}
          onSave={(v, p) => saveSupervisor(r, "supervisorPosition", v, p)} /> : <span className="block px-2">{r.supervisorPosition ?? "—"}</span>;
      case "started": return dateButton(r, "start");
      case "ended": return dateButton(r, "end");
      case "location":
        return editable ? <EditableCell field="location" value={r.location} label="Location" maxLength={255}
          onSave={(v, p) => saveCompany(r, "location", v, p)} />
          : <span className="block px-2">{r.location ?? "—"}</span>;
      case "department": return <span className="px-2"><DepartmentLabel name={r.departmentName} /></span>;
      case "status": return <span className="px-2">{r.status}</span>;
      case "year": return <span className="px-2">{r.year ?? "—"}</span>;
      case "deployedOn": return <span className="px-2">{r.deployedAt ? formatDeployed(r.deployedAt) : "—"}</span>;
      case "requiredHours":
        return <RequiredHoursCell editable={editable}
          value={{ hours: r.requiredHours, source: r.requiredSource, programHours: r.programHours }}
          onSave={(h, prev) => saveRequiredHours(r, h, prev)} />;
      case "requiredSource":
        return <span className="block px-2 py-1">{r.requiredHours === null ? "—" : r.requiredSource === "custom" ? "Custom" : "Program"}</span>;
      case "hours": return <span className="block px-2 py-1 tabular-nums">{formatHoursValue(r.renderedHours)}</span>;
      case "progress": {
        const pct = progressOf(r);
        if (pct === null) return <span className="block px-2 py-1 text-muted-foreground">No required hours</span>;
        return (
          <span className="flex flex-col gap-1 px-2 py-1">
            <span className="tabular-nums">{pct}%</span>
            <span className="h-1.5 w-full overflow-hidden rounded-full bg-muted" aria-hidden>
              <span className="block h-full rounded-full bg-[var(--chart-1)]" style={{ width: `${pct}%` }} />
            </span>
          </span>
        );
      }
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
              {r.departmentName === NO_DEPARTMENT_YET && !completed && (
                <DropdownMenuItem className="gap-2"
                  onClick={() => setDeploy({ student: { id: r.id, name }, company: { id: r.companyId, name: r.companyName } })}>
                  <Layers className="h-4 w-4" /> Assign a department
                </DropdownMenuItem>
              )}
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
  const departments = (filters?.departments ?? []).filter((d) => d.id === 0 || !ci.companyId || String(d.companyId) === ci.companyId);
  const rows = data?.rows ?? [];
  const offset = (ci.page - 1) * ci.size;
  const minWidth = NUM_W + visible.reduce((s, c) => s + c.width, 0) + 48;
  const settingsColumns = COMPANY_INFO_COLUMNS.map((c) => ({ key: c.key, label: c.label, group: c.group, locked: lockedColumns.includes(c.key) }));
  const sortOptions = COMPANY_INFO_COLUMNS.filter((c) => c.sort).map((c) => ({ key: c.sort!, label: c.label }));
  const { view } = ci;
  const grouped = view.group !== "none";
  const groups = new Map((data?.groups ?? []).map((g) => [g.key, g]));
  const groupKey = (r: CompanyInfoRow) => (view.group === "department" ? `d:${r.departmentId}` : `c:${r.companyId}`);
  const items: ({ kind: "group"; key: string } | { kind: "row"; row: CompanyInfoRow; index: number })[] = [];
  rows.forEach((r, index) => {
    const key = groupKey(r);
    if (grouped && (index === 0 || groupKey(rows[index - 1]) !== key)) items.push({ kind: "group", key });
    if (!grouped || !view.isCollapsed(key)) items.push({ kind: "row", row: r, index });
  });
  function groupHeader(key: string, as: "tr" | "li") {
    const g = groups.get(key);
    if (!g) return null;
    return (
      <GroupHeader as={as} colSpan={visible.length + 2} label={g.label}
        detail={`${g.rows} student${g.rows === 1 ? "" : "s"}`} collapsed={view.isCollapsed(key)} continued={g.startsBefore}
        onToggle={() => view.toggleCollapsed(key)} />
    );
  }

  function tableRow(r: CompanyInfoRow, idx: number) {
    return (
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
    );
  }

  function phoneCard(r: CompanyInfoRow) {
    return (
      <li key={r.id} data-edit-row className="flex items-start gap-2 p-3">
        <div className="min-w-0 flex-1">
          <button type="button" onClick={() => setViewing(r.id)} className="text-left text-sm font-medium hover:underline">
            {displayName(r)}
          </button>
          <p className="text-xs text-muted-foreground">
            {[r.studentNumber, r.subjectCode, r.ojtSubjectCode].filter((v) => v && v.trim()).join(" · ")}
            {r.accountState === "NOT_REGISTERED" && " · Not registered"}
          </p>
          {/* Batch 18: company sa unang linya, department sa mas maliit na ikalawang linya ("—" kapag wala) */}
          <p className="mt-1 break-words text-sm">{r.companyName}</p>
          <p className="break-words text-xs text-muted-foreground"><DepartmentLabel name={r.departmentName} /></p>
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
          {(!columns.isHidden("requiredHours") || !columns.isHidden("progress")) && (
            <dl className="mt-1 flex flex-col gap-1 text-xs">
              {!columns.isHidden("requiredHours") && (
                <div>
                  <dt className="text-muted-foreground">Required hours</dt>
                  <dd className="text-sm">
                    <RequiredHoursCell editable={editable}
                      value={{ hours: r.requiredHours, source: r.requiredSource, programHours: r.programHours }}
                      onSave={(h, prev) => saveRequiredHours(r, h, prev)} />
                  </dd>
                </div>
              )}
              {!columns.isHidden("progress") && (
                <div>
                  <dt className="text-muted-foreground">Progress (Checked hours)</dt>
                  <dd className="text-sm tabular-nums">
                    {progressOf(r) === null ? "No required hours"
                      : `${formatHoursValue(r.renderedHours)} of ${formatHoursValue(r.requiredHours)} · ${progressOf(r)}%`}
                  </dd>
                </div>
              )}
            </dl>
          )}
        </div>
        {actions(r)}
      </li>
    );
  }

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
            {departments.map((d) => (
              <NativeSelectOption key={d.id} value={String(d.id)}>
                {departmentFilterLabel(d, filters?.companies ?? [], !!ci.companyId)}
              </NativeSelectOption>
            ))}
          </NativeSelect>
          <NativeSelect aria-label="Filter by course" value={ci.section} onChange={(e) => ci.setFilter("section", e.target.value)}>
            <NativeSelectOption value="">All courses</NativeSelectOption>
            {(filters?.sections ?? []).map((s) => <NativeSelectOption key={s} value={s}>{s}</NativeSelectOption>)}
          </NativeSelect>
          {(filters?.subjectCodes ?? []).length > 0 && (
            <NativeSelect aria-label="Filter by subject code" value={ci.subjectCode} onChange={(e) => ci.setFilter("subjectCode", e.target.value)}>
              <NativeSelectOption value="">All subject codes</NativeSelectOption>
              {(filters?.subjectCodes ?? []).map((b) => <NativeSelectOption key={b} value={b}>{b}</NativeSelectOption>)}
            </NativeSelect>
          )}
          <NativeSelect aria-label="Filter by status" value={ci.status}
            onChange={(e) => ci.setFilter("status", e.target.value as CompanyInfoStatus)}>
            {STATUS_OPTIONS.map((o) => <NativeSelectOption key={o.value} value={o.value}>{o.label}</NativeSelectOption>)}
          </NativeSelect>
        </div>
        <div className="flex flex-wrap items-center gap-2 lg:ml-auto">
          <TableSettings
            columns={settingsColumns}
            hidden={columns.hidden}
            onToggle={columns.toggle}
            onReset={() => { columns.setHidden(DEFAULT_HIDDEN); view.reset(); }}
            sortOptions={sortOptions}
            sort={view.sort}
            onSortChange={view.setSort}
            groupOptions={[{ value: "none", label: "None" }, { value: "company", label: "Company" }, { value: "department", label: "Department" }]}
            group={view.group}
            onGroupChange={view.setGroup}
          >
            <p className="text-xs text-muted-foreground">
              Required hours come from your program (set by the director on Programs) unless you set a custom value for a
              student. Hours rendered count Checked DTRs only, as on the Dashboard.
            </p>
          </TableSettings>
          <ExportMenu disabled={!online || rows.length === 0} disabledReason={!online ? "Needs a connection" : "Nothing to export"}
            onExport={(kind) => exportCompanyInfo(ci.request, visible.map((c) => c.key), kind === "xlsx" ? "xlsx" : "csv", kind === "csv-all")} />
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

      {/* Batch 15: hindi tahimik na nawawala ang mga student na wala pang company o itinago ng Status filter */}
      {data && ((data.unplacedCount ?? 0) > 0 || (data.hiddenByStatus ?? 0) > 0) && (
        <div className="flex flex-col gap-1 rounded-lg border bg-muted/30 px-3 py-2 text-sm text-muted-foreground" data-company-info-hint>
          {(data.unplacedCount ?? 0) > 0 && (
            <p className="flex flex-wrap items-center gap-x-2 gap-y-1">
              <Info className="h-4 w-4 shrink-0" aria-hidden />
              <span>
                {data.unplacedCount} of your students {data.unplacedCount === 1 ? "isn't" : "aren't"} shown: no company assigned yet.
              </span>
              <Link to="/coordinator/host-training-establishments" className="font-medium text-primary underline-offset-4 hover:underline">
                Assign in Companies
              </Link>
            </p>
          )}
          {(data.hiddenByStatus ?? 0) > 0 && (
            <p className="flex flex-wrap items-center gap-x-2 gap-y-1">
              <Info className="h-4 w-4 shrink-0" aria-hidden />
              <span>
                {data.hiddenByStatus} placed {data.hiddenByStatus === 1 ? "student is" : "students are"} hidden by the Status filter.
              </span>
              <button type="button" className="font-medium text-primary underline-offset-4 hover:underline"
                onClick={() => ci.setFilter("status", "all")}>
                Show all
              </button>
            </p>
          )}
        </div>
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
                      return (
                        <th key={c.key} scope="col" aria-sort={c.sort ? ariaSort(view.sort, c.sort) : undefined}
                          className={cn("px-2 py-2 align-bottom font-medium", sticky && "sticky z-[2] bg-card")} style={sticky ? { left } : undefined}>
                          {c.sort ? <SortHeader label={c.label} field={c.sort} sort={view.sort} onSort={view.toggleSort} /> : c.label}
                        </th>
                      );
                    })}
                    <th scope="col" className="px-2 py-2"><span className="sr-only">Actions</span></th>
                  </tr>
                </thead>
                <tbody>
                  {items.map((it) => it.kind === "group"
                    ? <Fragment key={it.key}>{groupHeader(it.key, "tr")}</Fragment>
                    : tableRow(it.row, it.index))}
                </tbody>
              </table>
            </div>

            {/* Phone: card bawat student; ang dalawang petsa ay magkahiwalay na linya */}
            <ul className="flex flex-col divide-y md:hidden">
              {items.map((it) => it.kind === "group"
                ? <Fragment key={it.key}>{groupHeader(it.key, "li")}</Fragment>
                : phoneCard(it.row))}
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
          company={deploy.company ?? null}
          student={deploy.student}
          onDone={changed}
        />
      )}
      <RemoveFromCompanyDialog target={removing} onClose={() => setRemoving(null)} onDone={changed} />
    </div>
  );
}
