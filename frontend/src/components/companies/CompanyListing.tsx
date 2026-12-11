import { AddressCell } from "@/components/address/AddressCell";
import { patchCompanyAddress } from "@/components/company-info/api";
import { type AddressInput, isOldAddress } from "@/lib/address";
import { Fragment, useState } from "react";
import {
  Archive, ArchiveRestore, CheckCircle2, Ellipsis, Info, Paperclip, Pencil, Plus, Search, Trash2, WifiOff,
} from "lucide-react";
import { cn } from "@/lib/utils";
import { NO_SLOTS_YET } from "@/lib/companyDepartments";
import { CONTACT_MAX, NATURE_NOT_SPECIFIED, natureLabel, companyContactError, contactError, isApproved, supervisorEmailError, supervisorPositionError } from "@/lib/company";
import {
  MOA_MAX_WARNING_DAYS, MOA_MIN_WARNING_DAYS, type MoaState, moaInfo, setMoaWarningDays, useMoaWarningDays,
} from "@/lib/moa";
import { formatLongDate } from "@/lib/dates";
import { notify } from "@/lib/notify";
import { useConnection } from "@/offline/connection";
import { ariaSort } from "@/hooks/useTableView";
import type { CompanyItem, DepartmentItem } from "@/types/company";
import type { CompanyMatch, ListingRow } from "@/types/companyListing";
import { exportListing, exportSelected, patchListingCell, saveMoaWarningDays, type CellTarget } from "@/components/companies/listing/api";
import { SkillsCell } from "@/components/companies/listing/SkillsCell";
import { NatureCell } from "@/components/companies/listing/NatureCell";
import { CompanyBulkBar } from "@/components/companies/bulk/CompanyBulkBar";
import { RemoveCompanies } from "@/components/companies/bulk/RemoveCompanies";
import { SelectBox } from "@/components/tracking/SelectBox";
import { useRowSelection } from "@/hooks/useRowSelection";
import { MoaBadge, MoaLegend } from "@/components/moa/MoaBadge";
import { MOA_BAR, MOA_ROW_TINT } from "@/lib/moaStyles";
import { getErrorMessage } from "@/lib/errors";
import {
  LISTING_COLUMNS, LISTING_DEFAULT_HIDDEN, LISTING_LOCKED, LISTING_PAGE_SIZES, LISTING_STORAGE_KEY, type ListingColumn,
  type ListingColumnKey,
} from "@/components/companies/listing/columns";
import { useCompanyListing } from "@/components/companies/listing/useCompanyListing";
import { ApprovalBadge, SupervisorMissingBadge } from "@/components/companies/parts";
import { DataTablePagination } from "@/components/DataTablePagination";
import { ExportMenu } from "@/components/table/ExportMenu";
import { GroupHeader } from "@/components/table/GroupHeader";
import { SortHeader } from "@/components/table/SortHeader";
import { TableSettings } from "@/components/table/TableSettings";
import { useHiddenColumns } from "@/components/tracking/ColumnsMenu";
import { EditableCell } from "@/components/tracking/EditableCell";
import { Button, buttonVariants } from "@/components/ui/button";
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuSeparator, DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Input } from "@/components/ui/input";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { Skeleton } from "@/components/ui/skeleton";
import { ARCHIVED_TOOLTIP } from "@/lib/archivedSemester";
import { useSemesterReadOnly } from "@/hooks/useSemesterReadOnly";

const SEL_W = 40;
const NUM_W = 44;
const ACT_W = 52;

const STATUS_OPTIONS = [
  { value: "active", label: "Active" },
  { value: "archived", label: "Archived" },
  { value: "all", label: "All" },
] as const;

interface CompanyListingProps {
  semesterId: number;
  /** Ang buong listahan ng Companies (para sa mga dialog) */
  companies: CompanyItem[];
  /** Nagbabago kapag kinuha ulit ang datos ng Companies (hal. pagkatapos ng dialog): kinukuha ulit ang listahan */
  version: unknown;
  onAddCompany: () => void;
  onEditCompany: (company: CompanyItem) => void;
  onArchiveCompany: (company: CompanyItem) => void;
  onAddDepartment: (company: CompanyItem) => void;
  onEditDepartment: (company: CompanyItem, department: DepartmentItem) => void;
  onToggleApproval: (company: CompanyItem, department: DepartmentItem) => void;
  onArchiveDepartment: (company: CompanyItem, department: DepartmentItem) => void;
  onManageMoa: (company: CompanyItem, department: DepartmentItem) => void;
  onShowDeployed: (company: CompanyItem) => void;
  /** May binago sa isang cell: kunin ulit ang datos ng Companies (bilang sa taas, Companies tab) */
  onChanged: () => void;
}

const students = (n: number) => `${n} student${n === 1 ? "" : "s"}`;

/**
 * Batch 13: Companies → "Company & department list". Isang row = isang department (o company na walang department);
 * bawat field ay sariling column. Pagsasala, ayos (hanggang dalawa), pangkat ayon sa company at pahina sa server;
 * mga column, ayos at pangkat ay naaalala kada coordinator. Ang cell ay nae-edit (Enter/blur = save, Esc = cancel,
 * Tab = susunod); offline: basa lang.
 */
export function CompanyListing({
  semesterId, companies, version, onAddCompany, onEditCompany, onArchiveCompany, onAddDepartment, onEditDepartment,
  onToggleApproval, onArchiveDepartment, onManageMoa, onShowDeployed, onChanged,
}: CompanyListingProps) {
  const list = useCompanyListing(semesterId, version);
  const { view } = list;
  // Batch 24: read-only kapag naka-archive ang semester
  const { readOnly } = useSemesterReadOnly();
  const { online } = useConnection();
  const columns = useHiddenColumns(LISTING_STORAGE_KEY, LISTING_DEFAULT_HIDDEN);
  const visible = LISTING_COLUMNS.filter((c) => LISTING_LOCKED.includes(c.key) || !columns.isHidden(c.key));
  const [askAgain, setAskAgain] = useState(true);
  const [removing, setRemoving] = useState<CompanyMatch[] | null>(null);
  /** Bagong bar pagkatapos ng Remove: ang naiwang Undo ng nature ay hindi dapat mapagkamalang Undo ng Remove */
  const [removals, setRemovals] = useState(0);
  const warningDays = useMoaWarningDays();
  const [warnDraft, setWarnDraft] = useState<string | null>(null);

  /** Batch 14: kalagayan ng MOA ng row (walang kulay ang naka-archive at ang walang department) */
  function rowMoa(r: ListingRow): MoaState {
    if (r.departmentId === null || r.companyArchived || r.departmentArchived) return "none";
    return moaInfo(r.moaExpiration, warningDays, list.data?.today).state;
  }

  async function saveWarning(raw: string) {
    const n = Number(raw);
    if (!Number.isInteger(n) || n < MOA_MIN_WARNING_DAYS || n > MOA_MAX_WARNING_DAYS) {
      notify.error(`Enter a number of days from ${MOA_MIN_WARNING_DAYS} to ${MOA_MAX_WARNING_DAYS}.`);
      setWarnDraft(null);
      return;
    }
    if (n === warningDays) { setWarnDraft(null); return; }
    try {
      const res = await saveMoaWarningDays(n);
      setMoaWarningDays(res.days);
      notify.success(`MOAs ending within ${res.days} days are now marked "Expiring soon".`);
      list.reload();
      onChanged();
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't save the MOA warning period."));
    } finally {
      setWarnDraft(null);
    }
  }

  /** Batch 36: mga company na tumutugma sa filter, sa lahat ng pahina */
  const matches = list.data?.matches ?? [];
  const companyOf = (r: ListingRow) => companies.find((c) => c.id === r.companyId) ?? null;
  const departmentOf = (r: ListingRow) => companyOf(r)?.departments.find((d) => d.id === r.departmentId) ?? null;

  // ---------- Pag-save ng isang cell ----------
  async function save(r: ListingRow, target: CellTarget, field: string, value: string, seen: string | null,
    patch: (saved: string) => Partial<ListingRow>, match: (x: ListingRow) => boolean) {
    const id = target === "department" ? r.departmentId! : r.companyId;
    const res = await patchListingCell(target, id, field, value, seen);
    list.patchRows(match, patch(res.value ?? ""));
    if (res.affected > 1 && target !== "department") {
      notify.success(`Saved. Applies to ${students(res.affected)} at ${r.company}.`);
    }
    list.reload();
    onChanged();
  }

  /** Batch 29: ang address form ng company */
  async function saveAddress(r: ListingRow, payload: { address: string | null; addressParts: AddressInput | null; previous: string }) {
    const res = await patchCompanyAddress(r.companyId, payload);
    list.patchRows((x) => x.companyId === r.companyId,
      { address: res.value, location: res.location, addressParts: res.addressParts });
    notify.success(res.affected > 1 ? `Saved. Applies to ${students(res.affected)} at ${r.company}.` : "Company address saved.");
    list.reload();
    onChanged();
  }

  function companyField(r: ListingRow, field: "name" | "address" | "location" | "contactNumber", key: keyof ListingRow) {
    const current = (r[key] as string | null) ?? null;
    const n = r.companyStudents;
    return {
      note: n > 0 ? `Applies to ${students(n)} at this company.` : "Applies to every department of this company.",
      confirm: n > 0 && askAgain ? `This changes ${r.company} for all ${students(n)} placed there. Save?` : null,
      onSave: (v: string, previous?: string | null) =>
        save(r, "company", field, v, previous !== undefined ? previous : current,
          (saved) => ({ [key]: saved || null }) as Partial<ListingRow>, (x) => x.companyId === r.companyId),
      onTakeTheirs: (theirs: string | null) => list.patchRows((x) => x.companyId === r.companyId,
        { [key]: theirs } as Partial<ListingRow>),
    };
  }

  function supervisorField(r: ListingRow, field: "supervisorName" | "supervisorPosition" | "supervisorContactNumber" | "supervisorEmail",
    key: "supervisor" | "position" | "supervisorContact" | "supervisorEmail") {
    const toCompany = r.supervisorEditTarget === "company" || r.departmentId === null;
    const current = r[key];
    const n = toCompany ? r.companyStudents : r.departmentStudents;
    const match = (x: ListingRow) => (toCompany
      ? x.companyId === r.companyId && (x.supervisorEditTarget === "company" || x.departmentId === null)
      : x.departmentId === r.departmentId);
    return {
      note: toCompany
        ? `Company's immediate supervisor. Applies to ${students(n)} at this company.`
        : `This department's supervisor. Applies to ${students(n)}.`,
      confirm: toCompany && n > 0 && askAgain ? `This changes the immediate supervisor of ${r.company} for ${students(n)}. Save?` : null,
      onSave: (v: string, previous?: string | null) =>
        save(r, toCompany ? "companySupervisor" : "department", field, v, previous !== undefined ? previous : current,
          (saved) => ({ [key]: saved || null }) as Partial<ListingRow>, match),
      onTakeTheirs: (theirs: string | null) => list.patchRows(match, { [key]: theirs } as Partial<ListingRow>),
    };
  }

  function departmentField(r: ListingRow, field: "name" | "moaStart" | "moaExpiration" | "slots",
    key: "department" | "moaStart" | "moaExpiration" | "slots") {
    const raw = r[key];
    const current = raw === null || raw === undefined ? null : String(raw);
    return {
      note: field === "slots" && (r.filled ?? 0) > 0 ? `At least ${r.filled} (already placed).` : undefined,
      onSave: (v: string, previous?: string | null) =>
        save(r, "department", field, v, previous !== undefined ? previous : current,
          (saved) => ({ [key]: key === "slots" ? (saved ? Number(saved) : null) : saved || null }) as Partial<ListingRow>,
          (x) => x.departmentId === r.departmentId),
      onTakeTheirs: (theirs: string | null) => list.patchRows((x) => x.departmentId === r.departmentId,
        { [key]: key === "slots" ? (theirs ? Number(theirs) : null) : theirs } as Partial<ListingRow>),
    };
  }

  const frozen = (r: ListingRow) => r.companyArchived || r.departmentArchived;
  const canEdit = (r: ListingRow) => online && !frozen(r);

  /**
   * Batch 37 (e): ang Nature of business ay sa maliit na editor (hindi sa buong Edit company). Basa lang kapag offline,
   * naka-archive ang semester o ang company (ang department ay hindi mahalaga: buong company ang nature).
   */
  function natureCell(r: ListingRow, variant: "cell" | "phone") {
    const c = companyOf(r);
    if (!online || readOnly || r.companyArchived || !c) return null;
    return <NatureCell key={`${c.id}:${c.natureId}:${c.natureOther}`} semesterId={semesterId} company={r.company} label={r.nature}
      now={{ id: c.id, natureId: c.natureId, natureOther: c.natureOther }} natures={list.data?.natures ?? []} variant={variant}
      onSaved={(natureId, nature) => {
        list.patchRows((x) => x.companyId === r.companyId, { natureId, nature });
        list.reload();
        onChanged();
      }} />;
  }

  function text(v: string | number | null | undefined) {
    return v === null || v === undefined || v === "" ? <span className="text-muted-foreground">—</span> : v;
  }

  function moaDisplay(v: string, expiration = false) {
    return (
      <span className="flex flex-col items-start gap-1">
        {formatLongDate(v)}
        {expiration && <MoaBadge info={moaInfo(v, warningDays, list.data?.today)} />}
      </span>
    );
  }

  /** Ang laman ng isang cell sa desktop */
  function cell(r: ListingRow, key: ListingColumnKey) {
    const edit = canEdit(r);
    const hasDept = r.departmentId !== null;
    switch (key) {
      case "company":
        return (
          <div>
            {edit ? (
              <EditableCell field="company" value={r.company} label="Company name" maxLength={255}
                validate={(v) => (v ? null : "Company name is required.")} {...companyField(r, "name", "company")} />
            ) : <span className="block px-2 py-1 font-medium">{r.company}</span>}
            {r.possibleDuplicateOf.length > 0 && (
              <p className="flex items-start gap-1 px-2 text-xs text-muted-foreground">
                <Info className="mt-0.5 h-3 w-3 shrink-0" aria-hidden />
                Possible duplicate of {r.possibleDuplicateOf.map((d) => `"${d.name}"`).join(", ")}
              </p>
            )}
          </div>
        );
      case "nature":
        return natureCell(r, "cell") ?? <span className="block px-2 py-1">{text(natureLabel(r.nature))}</span>;
      case "address":
        // Batch 29: address form sa dialog (bahagi-bahagi, o ang buong tinype)
        return edit ? <AddressCell address={r.address} parts={r.addressParts} dialogTitle={`Address of ${r.company}`}
          description={r.companyStudents > 0 ? `Applies to ${students(r.companyStudents)} at this company.`
            : "Applies to every department of this company."}
          onSave={(payload) => saveAddress(r, payload)} />
          : <span className="block px-2 py-1">{text(r.address)}</span>;
      case "location":
        return edit ? <EditableCell field="location" value={r.location} label="Location" maxLength={255}
          {...companyField(r, "location", "location")} /> : <span className="block px-2 py-1">{text(r.location)}</span>;
      case "contact":
        return edit ? <EditableCell field="contact" value={r.contact} label="Contact no." kind="tel" maxLength={CONTACT_MAX}
          validate={companyContactError} {...companyField(r, "contactNumber", "contact")} />
          : <span className="block px-2 py-1">{text(r.contact)}</span>;
      case "department": {
        const c = companyOf(r);
        if (!hasDept) {
          return (
            <div className="flex flex-col items-start gap-1.5 px-2 py-1">
              <span className="text-xs text-muted-foreground">No departments yet</span>
              {online && c && !r.companyArchived && (
                <Button type="button" size="sm" variant="outline" onClick={() => onAddDepartment(c)}>
                  <Plus className="h-3.5 w-3.5" /> Add department
                </Button>
              )}
            </div>
          );
        }
        return edit ? <EditableCell field="department" value={r.department} label="Department" maxLength={255}
          validate={(v) => (v ? null : "Department name is required.")} {...departmentField(r, "name", "department")} />
          : <span className="block px-2 py-1">{text(r.department)}</span>;
      }
      case "approval":
        return <span className="block px-2 py-1">{r.approval ? <ApprovalBadge status={r.approval} /> : text(null)}</span>;
      case "supervisor":
        return (
          <div>
            {edit ? <EditableCell field="supervisor" value={r.supervisor} label="Supervisor" maxLength={255}
              {...supervisorField(r, "supervisorName", "supervisor")} /> : <span className="block px-2 py-1">{text(r.supervisor)}</span>}
            <p className="flex flex-wrap items-center gap-1 px-2 text-xs text-muted-foreground">
              {r.supervisorFrom === "company" && r.departmentId !== null && "Company's immediate supervisor"}
              {r.supervisorMissing && <SupervisorMissingBadge />}
            </p>
          </div>
        );
      case "position":
        return edit ? <EditableCell field="position" value={r.position} label="Position" maxLength={255}
          validate={(v) => (r.supervisorEditTarget === "company" ? supervisorPositionError(v) : null)}
          {...supervisorField(r, "supervisorPosition", "position")} /> : <span className="block px-2 py-1">{text(r.position)}</span>;
      case "supervisorContact":
        return edit ? <EditableCell field="supervisorContact" value={r.supervisorContact} label="Supervisor contact" kind="tel"
          maxLength={CONTACT_MAX} validate={(v) => (r.supervisorEditTarget === "company" ? companyContactError(v) : contactError(v))}
          {...supervisorField(r, "supervisorContactNumber", "supervisorContact")} />
          : <span className="block px-2 py-1">{text(r.supervisorContact)}</span>;
      case "supervisorEmail":
        return edit ? <EditableCell field="supervisorEmail" value={r.supervisorEmail} label="Supervisor email" kind="email"
          maxLength={255} validate={supervisorEmailError}
          {...supervisorField(r, "supervisorEmail", "supervisorEmail")} />
          : <span className="block break-all px-2 py-1">{text(r.supervisorEmail)}</span>;
      case "moaStart":
        if (!hasDept) return <span className="block px-2 py-1">{text(null)}</span>;
        return edit ? <EditableCell field="moaStart" value={r.moaStart} label="MOA start" kind="date"
          display={(v) => moaDisplay(v)} {...departmentField(r, "moaStart", "moaStart")} />
          : <span className="block px-2 py-1">{r.moaStart ? moaDisplay(r.moaStart) : text(null)}</span>;
      case "moaExpiration":
        if (!hasDept) return <span className="block px-2 py-1">{text(null)}</span>;
        return edit ? <EditableCell field="moaExpiration" value={r.moaExpiration} label="MOA expiration" kind="date"
          display={(v) => moaDisplay(v, true)}
          validate={(v) => (v && r.moaStart && v < r.moaStart ? "The MOA expiration can't be before its start date." : null)}
          {...departmentField(r, "moaExpiration", "moaExpiration")} />
          : <span className="block px-2 py-1">{r.moaExpiration ? moaDisplay(r.moaExpiration, true) : text(null)}</span>;
      case "moaFiles": {
        const c = companyOf(r);
        const d = departmentOf(r);
        if (!hasDept || !c || !d || (frozen(r) && r.moaFiles === 0)) return <span className="block px-2 py-1">{text(null)}</span>;
        return (
          <Button type="button" size="sm" variant={r.moaFiles > 0 ? "outline" : "ghost"} className="mx-1" disabled={!online && r.moaFiles === 0}
            onClick={() => onManageMoa(c, d)}>
            <Paperclip className="h-3.5 w-3.5" />
            {r.moaFiles > 0 ? `${r.moaFiles} file${r.moaFiles === 1 ? "" : "s"}` : "Upload"}
          </Button>
        );
      }
      case "slots":
        if (!hasDept) return <span className="block px-2 py-1">{text(null)}</span>;
        return edit ? <EditableCell field="slots" value={r.slots === null ? null : String(r.slots)} label="Slots" kind="number"
          validate={(v) => {
            const n = Number(v);
            if (!Number.isInteger(n) || n < 1 || n > 500) return "Slots must be a number from 1 to 500.";
            if (n < (r.filled ?? 0)) return `${r.filled} already placed. Slots can't be lower than that.`;
            return null;
          }} {...departmentField(r, "slots", "slots")} />
          : <span className="block px-2 py-1 tabular-nums">{text(r.slots)}</span>;
      case "filled":
        return <span className="block px-2 py-1 tabular-nums">{text(r.filled)}</span>;
      case "deployed": {
        const c = companyOf(r);
        if (!hasDept || !c) return <span className="block px-2 py-1">{text(null)}</span>;
        return (
          <Button type="button" variant="link" size="sm" className="h-auto px-2 py-1 tabular-nums"
            onClick={() => onShowDeployed(c)} aria-label={`${r.deployed} deployed. Show students at ${r.company}`}>
            {r.deployed}
          </Button>
        );
      }
      case "skills":
        return <SkillsCell companyId={r.companyId} company={r.company} skills={r.skills} editable={online && !r.companyArchived}
          variant="cell" onSaved={(skills) => list.patchRows((x) => x.companyId === r.companyId, { skills })} />;
      case "moaState":
        if (!hasDept) return <span className="block px-2 py-1">{text(null)}</span>;
        return <span className="block px-2 py-1"><MoaBadge info={moaInfo(r.moaExpiration, warningDays, list.data?.today)} showValid /></span>;
      case "companyStatus":
        return <span className="block px-2 py-1">{r.companyArchived ? "Archived" : "Active"}</span>;
      case "departmentStatus":
        return <span className="block px-2 py-1">{hasDept ? (r.departmentArchived ? "Archived" : "Active") : text(null)}</span>;
    }
  }

  /** Sa phone: ang halaga bilang teksto; ang pag-edit ay sa Edit company / Edit department */
  function phoneValue(r: ListingRow, key: ListingColumnKey) {
    switch (key) {
      case "approval": return r.approval ? <ApprovalBadge status={r.approval} /> : text(null);
      case "moaStart": return r.moaStart ? formatLongDate(r.moaStart) : text(null);
      case "moaExpiration": return r.moaExpiration ? moaDisplay(r.moaExpiration, true) : text(null);
      case "moaFiles": case "deployed": return cell(r, key);
      case "department": return r.departmentId === null ? cell(r, key) : text(r.department);
      case "skills":
        return <SkillsCell companyId={r.companyId} company={r.company} skills={r.skills} editable={online && !r.companyArchived}
          variant="phone" onSaved={(skills) => list.patchRows((x) => x.companyId === r.companyId, { skills })} />;
      case "moaState":
        return r.departmentId === null ? text(null) : <MoaBadge info={moaInfo(r.moaExpiration, warningDays, list.data?.today)} showValid />;
      case "companyStatus": return r.companyArchived ? "Archived" : "Active";
      case "departmentStatus": return r.departmentId === null ? text(null) : r.departmentArchived ? "Archived" : "Active";
      case "company": return <span className="font-medium">{r.company}</span>;
      case "nature": return natureCell(r, "phone") ?? text(natureLabel(r.nature));
      // Batch 29: maliit na paalala sa lumang tinype na address (ang pag-edit ay sa Edit company)
      case "address": return isOldAddress(r.address, r.addressParts) && canEdit(r)
        ? <>{text(r.address)}<span className="block text-xs text-muted-foreground">Old format. Tap to update the address.</span></>
        : text(r.address);
      case "location": return text(r.location);
      case "contact": return text(r.contact);
      case "supervisor": return text(r.supervisor);
      case "position": return text(r.position);
      case "supervisorContact": return text(r.supervisorContact);
      case "supervisorEmail": return <span className="break-all">{text(r.supervisorEmail)}</span>;
      case "slots": return text(r.slots);
      case "filled": return text(r.filled);
    }
  }

  const COMPANY_KEYS: ListingColumnKey[] = ["company", "nature", "address", "location", "contact"];
  const DEPT_KEYS: ListingColumnKey[] = ["department", "moaStart", "moaExpiration", "slots"];

  /** Sa phone, ang editable na field ay bukas sa dialog na may ganitong field */
  function phoneEdit(r: ListingRow, key: ListingColumnKey) {
    if (!canEdit(r)) return null;
    const c = companyOf(r);
    const d = departmentOf(r);
    if (!c) return null;
    // Batch 37 (e): ang nature ay may sariling maliit na editor (natureCell)
    if (key === "nature") return null;
    const supervisorKey = ["supervisor", "position", "supervisorContact", "supervisorEmail"].includes(key);
    if (COMPANY_KEYS.includes(key) || (supervisorKey && (r.supervisorEditTarget === "company" || !d))) {
      return () => onEditCompany(c);
    }
    if (d && (DEPT_KEYS.includes(key) || supervisorKey)) return () => onEditDepartment(c, d);
    return null;
  }

  function actions(r: ListingRow) {
    const c = companyOf(r);
    const d = departmentOf(r);
    if (!c) return null;
    const editable = Boolean(d) && !d!.archived && !c.archived && online;
    return (
      <DropdownMenu>
        <DropdownMenuTrigger className={buttonVariants({ variant: "ghost", size: "icon" })} aria-label={`Actions for ${r.company}${r.department ? `, ${r.department}` : ""}`}>
          <Ellipsis className="h-4 w-4" />
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end">
          {d && editable && (
            <>
              <DropdownMenuItem className="gap-2" onClick={() => onEditDepartment(c, d)}>
                <Pencil className="h-4 w-4" /> Edit department
              </DropdownMenuItem>
              <DropdownMenuItem className="gap-2" onClick={() => onToggleApproval(c, d)}>
                <CheckCircle2 className="h-4 w-4" /> {isApproved(d.status) ? "Mark as pending" : "Approve"}
              </DropdownMenuItem>
            </>
          )}
          {d && (
            <DropdownMenuItem className="gap-2" onClick={() => onManageMoa(c, d)}>
              <Paperclip className="h-4 w-4" /> Signed MOA files
            </DropdownMenuItem>
          )}
          {d && !c.archived && online && (
            <DropdownMenuItem className="gap-2" onClick={() => onArchiveDepartment(c, d)}>
              {d.archived ? <ArchiveRestore className="h-4 w-4" /> : <Archive className="h-4 w-4" />}
              {d.archived ? "Restore department" : "Archive department"}
            </DropdownMenuItem>
          )}
          {d && <DropdownMenuSeparator />}
          {!c.archived && online && (
            <>
              <DropdownMenuItem className="gap-2" onClick={() => onAddDepartment(c)}>
                <Plus className="h-4 w-4" /> Add department
              </DropdownMenuItem>
              <DropdownMenuItem className="gap-2" onClick={() => onEditCompany(c)}>
                <Pencil className="h-4 w-4" /> Edit company
              </DropdownMenuItem>
            </>
          )}
          {online && (
            <DropdownMenuItem className="gap-2" onClick={() => onArchiveCompany(c)}>
              {c.archived ? <ArchiveRestore className="h-4 w-4" /> : <Archive className="h-4 w-4" />}
              {c.archived ? "Restore company" : "Archive company"}
            </DropdownMenuItem>
          )}
          {online && !readOnly && (
            <DropdownMenuItem className="gap-2" variant="destructive" onClick={() => setRemoving(matches.filter((m) => m.id === c.id))}>
              <Trash2 className="h-4 w-4" /> Remove company
            </DropdownMenuItem>
          )}
        </DropdownMenuContent>
      </DropdownMenu>
    );
  }

  const { data } = list;
  const rows = data?.rows ?? [];
  const groups = new Map((data?.groups ?? []).map((g) => [g.key, g]));
  // Batch 36: ang pinipili ay ang company; ang isang company ay puwedeng may maraming hilera (department)
  const pageCompanies = [...new Set(rows.map((r) => r.companyId))];
  const selection = useRowSelection(matches.map((m) => m.id), pageCompanies, String(semesterId));
  const selectedCompanies = matches.filter((m) => selection.isSelected(m.id));
  const grouped = view.group === "company";
  const offset = (list.page - 1) * list.size;
  const minWidth = SEL_W + NUM_W + visible.reduce((s, c) => s + c.width, 0) + ACT_W;
  const sortOptions = LISTING_COLUMNS.filter((c) => c.sort && c.key !== "departmentStatus")
    .map((c) => ({ key: c.sort!, label: c.key === "companyStatus" ? "Status" : c.label }));
  const settingsColumns = LISTING_COLUMNS.map((c) => ({ key: c.key, label: c.label, group: c.group, locked: LISTING_LOCKED.includes(c.key) }));

  /** Mga hanay kasama ang hanay ng pangkat; ang nakatiklop na pangkat ay walang hanay sa ilalim */
  const items: ({ kind: "group"; key: string } | { kind: "row"; row: ListingRow; index: number })[] = [];
  rows.forEach((r, index) => {
    const key = `c:${r.companyId}`;
    if (grouped && (index === 0 || rows[index - 1].companyId !== r.companyId)) items.push({ kind: "group", key });
    if (!grouped || !view.isCollapsed(key)) items.push({ kind: "row", row: r, index });
  });

  function groupHeader(key: string, as: "tr" | "li") {
    const g = groups.get(key);
    if (!g) return null;
    return (
      <GroupHeader as={as} colSpan={visible.length + 3} label={g.label}
        detail={`${g.rows} ${g.rows === 1 ? "row" : "rows"} · ${students(g.students)} deployed`}
        collapsed={view.isCollapsed(key)} continued={g.startsBefore} onToggle={() => view.toggleCollapsed(key)} />
    );
  }

  function columnHeader(c: ListingColumn) {
    return c.sort ? <SortHeader label={c.label} field={c.sort} sort={view.sort} onSort={view.toggleSort} /> : c.label;
  }

  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-col gap-2 lg:flex-row lg:flex-wrap lg:items-center">
        <div className="relative w-full lg:w-72">
          <Search className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" />
          <Input placeholder="Search company, department, supervisor…" className="pl-9" value={list.q}
            onChange={(e) => list.setQ(e.target.value)} aria-label="Search the company and department list" />
        </div>
        <div className="grid grid-cols-2 gap-2 sm:flex sm:flex-wrap">
          <NativeSelect aria-label="Filter by nature" value={list.natureId} onChange={(e) => list.setFilter("natureId", e.target.value)}>
            <NativeSelectOption value="">All natures</NativeSelectOption>
            <NativeSelectOption value="0">{NATURE_NOT_SPECIFIED}</NativeSelectOption>
            {(data?.natures ?? []).map((n) => <NativeSelectOption key={n.id} value={String(n.id)}>{n.name}</NativeSelectOption>)}
          </NativeSelect>
          <NativeSelect aria-label="Filter by approval" value={list.approval} onChange={(e) => list.setFilter("approval", e.target.value)}>
            <NativeSelectOption value="all">Any approval</NativeSelectOption>
            <NativeSelectOption value="approved">Approved</NativeSelectOption>
            <NativeSelectOption value="pending">Pending</NativeSelectOption>
          </NativeSelect>
          <NativeSelect aria-label="Filter by slots" value={list.slots} onChange={(e) => list.setFilter("slots", e.target.value)}>
            <NativeSelectOption value="all">Any slots</NativeSelectOption>
            <NativeSelectOption value="open">With open slots</NativeSelectOption>
            <NativeSelectOption value="full">Full</NativeSelectOption>
            <NativeSelectOption value="none">{NO_SLOTS_YET}</NativeSelectOption>
          </NativeSelect>
          <NativeSelect aria-label="Filter by status" value={list.status} onChange={(e) => list.setFilter("status", e.target.value)}>
            {STATUS_OPTIONS.map((o) => <NativeSelectOption key={o.value} value={o.value}>{o.label}</NativeSelectOption>)}
          </NativeSelect>
        </div>
        <div className="flex flex-wrap items-center gap-2 lg:ml-auto">
          <TableSettings
            columns={settingsColumns}
            hidden={columns.hidden}
            onToggle={columns.toggle}
            onReset={() => { columns.setHidden(LISTING_DEFAULT_HIDDEN); view.reset(); list.setFilter("duplicates", false); }}
            sortOptions={sortOptions}
            sort={view.sort}
            onSortChange={view.setSort}
            groupOptions={[{ value: "none", label: "None" }, { value: "company", label: "Company" }]}
            group={view.group}
            onGroupChange={view.setGroup}
          >
            <label className="flex min-h-8 items-center gap-2 text-sm">
              <input type="checkbox" className="size-4 accent-primary" checked={list.duplicates}
                onChange={(e) => list.setFilter("duplicates", e.target.checked)} />
              Only possible duplicate companies{data ? ` (${data.duplicates})` : ""}
            </label>
            <div className="flex flex-col gap-1">
              <label htmlFor="moa-warning-days" className="text-sm">Mark an MOA "Expiring soon" this many days before it ends</label>
              <div className="flex items-center gap-2">
                <Input id="moa-warning-days" type="number" inputMode="numeric" min={MOA_MIN_WARNING_DAYS} max={MOA_MAX_WARNING_DAYS}
                  className="h-8 w-24" disabled={!online} value={warnDraft ?? String(warningDays)}
                  onChange={(e) => setWarnDraft(e.target.value)}
                  onBlur={(e) => { if (warnDraft !== null) void saveWarning(e.target.value); }}
                  onKeyDown={(e) => { if (e.key === "Enter") (e.target as HTMLInputElement).blur(); }}
                  aria-describedby="moa-warning-help" />
                <span className="text-sm text-muted-foreground">days</span>
              </div>
              <p id="moa-warning-help" className="text-xs text-muted-foreground">
                {MOA_MIN_WARNING_DAYS} to {MOA_MAX_WARNING_DAYS} days. Saved to your account, so it's the same on every device.
              </p>
            </div>
            <label className="flex min-h-8 items-center gap-2 text-sm">
              <input type="checkbox" className="size-4 accent-primary" checked={askAgain} onChange={(e) => setAskAgain(e.target.checked)} />
              Ask before saving a change that applies to many students
            </label>
            <p className="text-xs text-muted-foreground">
              Possible duplicates are only a hint (similar names, like "ABC Corp" and "ABC Corp."). Nothing is merged.
            </p>
          </TableSettings>
          <ExportMenu disabled={!online || rows.length === 0} disabledReason={!online ? "Needs a connection" : "Nothing to export"}
            onExport={(kind) => exportListing(list.request, kind === "xlsx" ? "xlsx" : "csv", visible.map((c) => c.key), kind === "csv-all")} />
        </div>
      </div>

      {!online ? (
        <p className="flex items-center gap-2 rounded-lg border bg-muted/50 px-3 py-2 text-sm text-muted-foreground">
          <WifiOff className="h-4 w-4 shrink-0" /> You're offline. Editing is off until you're back online. Showing the last saved list.
        </p>
      ) : (
        <p className="text-xs text-muted-foreground">
          <span className="max-md:hidden">
            One row per department. Click a cell to edit it (Enter or click away to save, Esc to cancel, Tab for the next cell).{" "}
          </span>
          <span className="md:hidden">One card per department. Tap a field to change it. </span>
          Company name, address, contact and the company's supervisor change the company for every student placed there.
        </p>
      )}

      {/* Batch 14: mabilis na chip ng MOA at paliwanag ng kulay */}
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
        <div className="flex flex-wrap gap-2" role="group" aria-label="MOA quick filters">
          {([
            { value: "expiring", label: "Expiring soon", count: data?.moaExpiring, tone: "var(--chart-3)" },
            { value: "expired", label: "Expired", count: data?.moaExpired, tone: "var(--chart-4)" },
          ] as const).map((c) => {
            const on = list.moa === c.value;
            return (
              <button key={c.value} type="button" aria-pressed={on}
                onClick={() => list.setFilter("moa", on ? "all" : c.value)}
                className={cn("inline-flex min-h-9 items-center gap-2 rounded-full border px-3 text-sm transition-colors",
                  "focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring",
                  on ? "border-foreground/40 bg-muted font-medium" : "hover:bg-muted/60")}>
                <span className="h-3 w-1 rounded-sm" style={{ background: c.tone }} aria-hidden />
                {c.label}
                {c.count !== undefined && <span className="tabular-nums text-muted-foreground">{c.count}</span>}
              </button>
            );
          })}
        </div>
        <MoaLegend warningDays={warningDays} className="sm:ml-auto" />
      </div>

      {list.error && <p className="text-sm text-destructive">{list.error}</p>}

      {/* Batch 36: piliin ang lahat ng tumutugma, sa lahat ng pahina */}
      {selection.pageChecked && matches.length > pageCompanies.length && (
        <div className="rounded-lg bg-muted/60 p-2 text-center text-sm max-md:hidden">
          {selection.allFilteredSelected ? (
            <>All {matches.length} matching companies are selected.{" "}
              <button type="button" className="font-medium text-primary underline" onClick={selection.clear}>Clear selection</button></>
          ) : (
            <>All {pageCompanies.length} companies on this page are selected.{" "}
              <button type="button" className="font-medium text-primary underline" onClick={selection.selectAllFiltered}>
                Select all {matches.length} matching
              </button></>
          )}
        </div>
      )}
      {matches.length > 0 && (
        <label className="flex min-h-11 items-center gap-2 text-sm md:hidden">
          <SelectBox className="h-5 w-5" checked={selection.allFilteredSelected} indeterminate={selection.count > 0}
            label={`Select all ${matches.length} matching companies`}
            onChange={(on) => (on ? selection.selectAllFiltered() : selection.clear())} />
          Select all {matches.length} matching
        </label>
      )}

      <div className="isolate rounded-xl border bg-card">
        {list.loading && !data ? (
          <div className="flex flex-col gap-2 p-4" aria-busy="true">
            {Array.from({ length: 6 }).map((_, i) => <Skeleton key={i} className="h-10 w-full" />)}
          </div>
        ) : rows.length === 0 ? (
          <div className="flex flex-col items-center gap-3 px-4 py-12 text-center">
            <p className="text-sm text-muted-foreground">
              {list.filtered ? "Nothing matches your filters." : "No companies yet. Add a company and its departments."}
            </p>
            {list.filtered ? (
              <Button type="button" variant="outline" size="sm" onClick={list.resetFilters}>Reset filters</Button>
            ) : online && (
              <Button type="button" size="sm" disabled={readOnly} title={readOnly ? ARCHIVED_TOOLTIP : undefined} onClick={onAddCompany}>
                <Plus className="h-3.5 w-3.5" /> Add company
              </Button>
            )}
          </div>
        ) : (
          <>
            <div className="overflow-x-auto max-md:hidden">
              <table className="w-full table-fixed border-collapse text-sm" style={{ minWidth }}>
                <colgroup>
                  <col style={{ width: SEL_W }} />
                  <col style={{ width: NUM_W }} />
                  {visible.map((c) => <col key={c.key} style={{ width: c.width }} />)}
                  <col style={{ width: ACT_W }} />
                </colgroup>
                <thead>
                  <tr className="border-b text-left text-xs text-muted-foreground">
                    <th scope="col" className="py-2 pl-3 align-bottom">
                      <SelectBox checked={selection.pageChecked} indeterminate={selection.pageIndeterminate}
                        label="Select all companies on this page" onChange={selection.togglePage} />
                    </th>
                    <th scope="col" className="px-2 py-2 font-medium">#</th>
                    {visible.map((c) => (
                      <th key={c.key} scope="col" aria-sort={c.sort ? ariaSort(view.sort, c.sort) : undefined}
                        className="px-2 py-2 align-bottom font-medium">
                        {columnHeader(c)}
                      </th>
                    ))}
                    <th scope="col" className="px-2 py-2"><span className="sr-only">Actions</span></th>
                  </tr>
                </thead>
                <tbody>
                  {items.map((it) => it.kind === "group" ? (
                    <Fragment key={it.key}>{groupHeader(it.key, "tr")}</Fragment>
                  ) : (
                    <tr key={it.row.key} className={cn("border-b align-top last:border-0 hover:bg-muted/30", frozen(it.row) && "opacity-60",
                      MOA_ROW_TINT[rowMoa(it.row)])}>
                      <td className={cn("py-2 pl-3", MOA_BAR[rowMoa(it.row)])}>
                        <SelectBox checked={selection.isSelected(it.row.companyId)} label={`Select ${it.row.company}`}
                          onChange={() => selection.toggle(it.row.companyId)} />
                      </td>
                      <td className="px-2 py-2 text-muted-foreground tabular-nums">{offset + it.index + 1}</td>
                      {visible.map((c) => (
                        <td key={c.key} className="whitespace-normal break-words px-0 py-1">{cell(it.row, c.key)}</td>
                      ))}
                      <td className="px-1 py-1 text-right">{actions(it.row)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            {/* Phone: card bawat row; bawat nakikitang field ay may sariling linya na may label */}
            <ul className="flex flex-col md:hidden">
              {items.map((it) => it.kind === "group" ? (
                <Fragment key={it.key}>{groupHeader(it.key, "li")}</Fragment>
              ) : (
                <li key={it.row.key} data-edit-row className={cn("relative border-b p-3 last:border-0", frozen(it.row) && "opacity-60",
                  MOA_ROW_TINT[rowMoa(it.row)], MOA_BAR[rowMoa(it.row)])}>
                  <div className="absolute right-2 top-2">{actions(it.row)}</div>
                  <label className="mb-1 flex min-h-11 w-fit items-center gap-2 text-sm">
                    <SelectBox className="h-5 w-5" checked={selection.isSelected(it.row.companyId)} label={`Select ${it.row.company}`}
                      onChange={() => selection.toggle(it.row.companyId)} />
                    Select company
                  </label>
                  <dl className="flex flex-col gap-2 pr-10">
                    {visible.map((c) => {
                      const edit = phoneEdit(it.row, c.key);
                      return (
                        <div key={c.key} className="min-w-0">
                          <dt className="text-xs font-medium text-muted-foreground">{c.label}</dt>
                          <dd className="break-words text-sm">
                            {edit ? (
                              <button type="button" onClick={edit} aria-label={`Edit ${c.label}`}
                                className="inline-flex min-h-11 w-full items-start gap-1.5 text-left">
                                <span className="min-w-0 flex-1">{phoneValue(it.row, c.key)}</span>
                                <Pencil className="mt-1 h-3.5 w-3.5 shrink-0 text-muted-foreground" aria-hidden />
                              </button>
                            ) : phoneValue(it.row, c.key)}
                          </dd>
                          {c.key === "company" && it.row.possibleDuplicateOf.length > 0 && (
                            <p className="text-xs text-muted-foreground">
                              Possible duplicate of {it.row.possibleDuplicateOf.map((d) => `"${d.name}"`).join(", ")}
                            </p>
                          )}
                        </div>
                      );
                    })}
                  </dl>
                </li>
              ))}
            </ul>
          </>
        )}
        {data && data.total > 0 && (
          <DataTablePagination page={list.page} pageSize={list.size} total={data.total} pageSizeOptions={[...LISTING_PAGE_SIZES]}
            onPageChange={list.setPage} onPageSizeChange={list.setSize} />
        )}
      </div>

      <CompanyBulkBar key={`${semesterId}:${removals}`} semesterId={semesterId} selected={selectedCompanies} natures={data?.natures ?? []}
        filtered={list.filtered} online={online} readOnly={readOnly} onClear={selection.clear}
        onDone={() => { list.reload(); onChanged(); }}
        onExport={(format) => exportSelected(list.request, format, visible.map((c) => c.key), selection.selectedIds)}
        onRemove={() => setRemoving(selectedCompanies)} />
      <RemoveCompanies semesterId={semesterId} targets={removing} onClose={() => setRemoving(null)}
        onDone={() => { setRemovals((x) => x + 1); selection.clear(); list.reload(); onChanged(); }} />
    </div>
  );
}
