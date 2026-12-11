import { AddressCell } from "@/components/address/AddressCell";
import type { AddressInput } from "@/lib/address";
import type { ReactNode } from "react";
import { Archive, ArchiveRestore, Eye } from "lucide-react";
import { cn } from "@/lib/utils";
import { ariaSort, type TableView } from "@/hooks/useTableView";
import { GENDERS, YEARS, required, validEmail, validNumber, courseCodeError, subjectCodeError } from "@/lib/students";
import { accountStateOf } from "@/lib/accountState";
import { contactsLineError, contactsOf, joinContacts } from "@/lib/contactNumbers";
import { moaLabel } from "@/lib/moa";
import { cardColumns, cellText } from "@/lib/studentsList";
import type { StudentRow } from "@/types/students";
import { studentColumn, type StudentColumnKey } from "@/components/students/listColumns";
import { DepartmentLabel } from "@/components/companies/DepartmentLabel";
import { MoaBadge } from "@/components/moa/MoaBadge";
import { SortHeader } from "@/components/table/SortHeader";
import { EditableCell } from "@/components/tracking/EditableCell";
import { AccountStateBadge } from "@/components/students/AccountStateBadge";
import { RequiredHoursCell } from "@/components/students/RequiredHoursCell";
import { SelectCell } from "@/components/students/SelectCell";
import { Button } from "@/components/ui/button";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";

/** Mga field na puwedeng i-edit sa listahan (kapareho ng PATCH /student-management/{id}) */
export type StudentField =
  | "studentNumber" | "lastname" | "firstname" | "middleInitial" | "gender" | "year" | "course" | "ojtSubjectCode"
  | "contact" | "contacts" | "email" | "birthday" | "address";

const HEAD = "px-2";
const CELL = "whitespace-normal px-1 py-1 align-top";
const TEXT = "px-3 py-2 align-top text-sm";
const SELECT_W = 40;
const ACTIONS_W = 120;

/**
 * Batch 18: ang Students list ayon sa piniling mga column (Advanced settings). Table mula md pataas; sa phone, card
 * na laging may pangalan, Student ID, status at badge, at ang unang tatlong piniling column. Ang checkbox at Actions
 * ay laging nandiyan (bulk bar, View, Archive).
 */
export function StudentsTable({
  rows, offset, columns, hidden, view, selectedIds, pageAllSelected, onToggleSelect, onTogglePage, onSave, onSaveAddress,
  onRequiredHours, onView, onArchive,
}: {
  rows: StudentRow[];
  offset: number;
  /** Mga nakikitang column, sa ayos */
  columns: StudentColumnKey[];
  hidden: Set<string>;
  view: TableView;
  selectedIds: Set<number>;
  pageAllSelected: boolean;
  onToggleSelect: (id: number) => void;
  onTogglePage: () => void;
  onSave: (row: StudentRow, field: StudentField, value: string) => Promise<void>;
  /** Batch 29: ang address form (dialog) */
  onSaveAddress?: (row: StudentRow, payload: { address: string | null; addressParts: AddressInput | null; previous: string }) => Promise<void>;
  onRequiredHours: (row: StudentRow, hours: number | null, previous: number | null) => Promise<void>;
  onView: (id: number) => void;
  onArchive: (row: StudentRow) => void;
}) {
  const minWidth = SELECT_W + ACTIONS_W + columns.reduce((sum, k) => sum + (studentColumn(k)?.width ?? 120), 0);
  const card = cardColumns(hidden);

  function empty(text = "—") {
    return <span className="text-muted-foreground">{text}</span>;
  }

  /** Ang laman ng isang cell (table) */
  function cell(s: StudentRow, key: StudentColumnKey, index: number): ReactNode {
    switch (key) {
      case "num": return <span className="text-muted-foreground">{offset + index + 1}</span>;
      case "studentNumber":
        return <EditableCell value={s.studentNumber} label="Student number" maxLength={50}
          validate={(v) => validNumber(v)} onSave={(v) => onSave(s, "studentNumber", v)} />;
      case "lastname":
        return <EditableCell value={s.lastname} label="Last name" maxLength={100}
          validate={required("Last name")} onSave={(v) => onSave(s, "lastname", v)} />;
      case "firstname":
        return <EditableCell value={s.firstname} label="First name" maxLength={100}
          validate={required("First name")} onSave={(v) => onSave(s, "firstname", v)} />;
      case "middleInitial":
        return <EditableCell value={s.middleInitial} label="Middle initial" maxLength={3}
          onSave={(v) => onSave(s, "middleInitial", v)} />;
      case "gender":
        return <SelectCell value={s.gender} label="Sex at birth" options={GENDERS} onSave={(v) => onSave(s, "gender", v)} />;
      case "course":
        return <EditableCell value={s.subjectCode} label="Course" maxLength={50}
          validate={(v) => required("Course")(v) ?? courseCodeError(v)} onSave={(v) => onSave(s, "course", v)} />;
      case "ojtSubjectCode":
        return <EditableCell value={s.ojtSubjectCode ?? null} label="Subject code" maxLength={50}
          validate={subjectCodeError} onSave={(v) => onSave(s, "ojtSubjectCode", v)} />;
      case "year":
        return <SelectCell value={s.year} label="Year" options={YEARS} onSave={(v) => onSave(s, "year", v)} />;
      case "email":
        return <EditableCell value={s.email} label="Email" maxLength={255} validate={validEmail}
          onSave={(v) => onSave(s, "email", v)} />;
      case "contacts":
        return <EditableCell value={joinContacts(contactsOf(s))} label="Contact numbers"
          placeholder="Separate numbers with /" maxLength={1300} validate={(v) => contactsLineError(v)}
          onSave={(v) => onSave(s, "contacts", v)} />;
      // Gaya ng drawer: ang birthday at address ay ine-edit lang kapag naka-register na ang student (Batch 14)
      case "birthday":
        return s.registered
          ? <EditableCell value={s.birthday ? s.birthday.slice(0, 10) : ""} label="Birthday (YYYY-MM-DD)" maxLength={10}
              onSave={(v) => onSave(s, "birthday", v)} />
          : <span className="block px-2 py-1">{cellText(s, key) || empty()}</span>;
      case "address":
        return s.registered
          ? <AddressCell address={s.address} parts={s.addressParts} required={false}
              dialogTitle={`Address of ${s.firstname} ${s.lastname}`}
              onSave={(payload) => (onSaveAddress ? onSaveAddress(s, payload) : Promise.resolve())} />
          : <span className="block break-words px-2 py-1">{s.address || empty()}</span>;
      case "company":
        return s.companyName ? <span className="block break-words">{s.companyName}</span> : empty("Not placed");
      case "department":
        return s.companyName ? <DepartmentLabel name={s.departmentName} /> : empty();
      case "account":
        return <AccountStateBadge state={accountStateOf(s)} showRegistered />;
      case "moa":
        return s.moaState
          ? <MoaBadge info={{ state: s.moaState, daysLeft: s.moaDaysLeft ?? null, label: moaLabel(s.moaDaysLeft ?? null, s.moaState) }} showValid />
          : empty();
      case "requiredHours":
        return <RequiredHoursCell editable
          value={{ hours: s.requiredHours ?? null, source: s.requiredSource ?? null, programHours: s.programHours ?? null }}
          onSave={(h, prev) => onRequiredHours(s, h, prev)} />;
      default: {
        const t = cellText(s, key);
        return t ? <span className="block break-words">{t}</span> : empty();
      }
    }
  }

  /** Mga cell na may sariling editor: walang dagdag na padding (gaya ng dati) */
  const EDITOR: StudentColumnKey[] = ["studentNumber", "lastname", "firstname", "middleInitial", "gender", "course",
    "ojtSubjectCode", "year", "email", "contacts", "birthday", "address", "requiredHours"];

  /** Teksto ng isang linya sa card (read-only; ang pag-edit ay sa drawer o sa table) */
  function cardValue(s: StudentRow, key: StudentColumnKey): ReactNode {
    if (key === "department") return s.companyName ? <DepartmentLabel name={s.departmentName} /> : "—";
    if (key === "company") return s.companyName ?? "Not placed";
    return cellText(s, key) || "—";
  }

  return (
    <>
      {/* Phone: mga card */}
      <ul className="divide-y rounded-xl border bg-card md:hidden" aria-label="Students">
        {rows.map((s) => (
          <li key={s.id} className={cn("flex items-start gap-3 p-3", s.archived && "opacity-60")}>
            <input type="checkbox" className="mt-1 size-4 shrink-0 accent-primary"
              aria-label={`Select ${s.firstname} ${s.lastname}`} checked={selectedIds.has(s.id)}
              onChange={() => onToggleSelect(s.id)} />
            <div className="min-w-0 flex-1">
              <button type="button" onClick={() => onView(s.id)}
                className="max-w-full break-words text-left text-sm font-medium hover:underline">
                {s.lastname.toUpperCase()}, {s.firstname}{s.middleInitial ? ` ${s.middleInitial.replace(/\.?$/, ".")}` : ""}
              </button>
              <p className="break-words text-xs text-muted-foreground">
                {[s.studentNumber, s.subjectCode].filter((v) => v && v.trim()).join(" · ")}
              </p>
              <div className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-1 text-xs">
                <span>{s.status}</span>
                <AccountStateBadge state={accountStateOf(s)} showRegistered />
              </div>
              {card.length > 0 && (
                <dl className="mt-1 flex flex-col gap-0.5 text-xs">
                  {card.map((k) => (
                    <div key={k} className="flex min-w-0 gap-1">
                      <dt className="shrink-0 text-muted-foreground">{studentColumn(k)?.label}:</dt>
                      <dd className="min-w-0 break-words">{cardValue(s, k)}</dd>
                    </div>
                  ))}
                </dl>
              )}
            </div>
            <div className="flex shrink-0 flex-col gap-1">
              <Button type="button" variant="ghost" size="icon" aria-label="View profile" title="View profile"
                onClick={() => onView(s.id)}>
                <Eye className="h-4 w-4" />
              </Button>
              <Button type="button" variant="ghost" size="icon" aria-label={s.archived ? "Restore" : "Archive"}
                title={s.archived ? "Restore" : "Archive"} onClick={() => onArchive(s)}>
                {s.archived ? <ArchiveRestore className="h-4 w-4" /> : <Archive className="h-4 w-4" />}
              </Button>
            </div>
          </li>
        ))}
      </ul>

      {/* md pataas: table */}
      <div className="hidden overflow-x-auto overscroll-x-contain rounded-xl border bg-card md:block">
        <Table style={{ minWidth }}>
          <TableHeader>
            <TableRow>
              <TableHead className={HEAD} style={{ width: SELECT_W }}>
                <input type="checkbox" className="h-4 w-4 accent-primary" aria-label="Select all on this page"
                  checked={pageAllSelected} onChange={onTogglePage} />
              </TableHead>
              {columns.map((k) => {
                const c = studentColumn(k);
                if (!c) return null;
                return (
                  <TableHead key={k} className={HEAD} style={{ width: c.width }}
                    aria-sort={c.sortable ? ariaSort(view.sort, k) : undefined}>
                    {c.sortable
                      ? <SortHeader label={c.label} field={k} sort={view.sort} onSort={view.toggleSort} />
                      : k === "num" ? "No." : c.label}
                  </TableHead>
                );
              })}
              <TableHead className={cn(HEAD, "text-right")} style={{ width: ACTIONS_W }}>Actions</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {rows.map((s, i) => (
              <TableRow key={s.id} className={cn(s.archived && "opacity-60")}
                data-state={selectedIds.has(s.id) ? "selected" : undefined}>
                <TableCell className="px-2 py-2 align-top">
                  <input type="checkbox" className="h-4 w-4 accent-primary"
                    aria-label={`Select ${s.firstname} ${s.lastname}`} checked={selectedIds.has(s.id)}
                    onChange={() => onToggleSelect(s.id)} />
                </TableCell>
                {columns.map((k) => (
                  <TableCell key={k}
                    className={cn(k === "num" ? "px-2 py-2 align-top" : EDITOR.includes(k) ? CELL : TEXT,
                      k === "studentNumber" && "whitespace-nowrap")}>
                    {cell(s, k, i)}
                  </TableCell>
                ))}
                <TableCell className="px-2 py-2 text-right align-top">
                  <div className="flex justify-end gap-1">
                    <Button type="button" variant="ghost" size="icon" aria-label="View profile" title="View profile"
                      onClick={() => onView(s.id)}>
                      <Eye className="h-4 w-4" />
                    </Button>
                    <Button type="button" variant="ghost" size="icon" aria-label={s.archived ? "Restore" : "Archive"}
                      title={s.archived ? "Restore" : "Archive"} onClick={() => onArchive(s)}>
                      {s.archived ? <ArchiveRestore className="h-4 w-4" /> : <Archive className="h-4 w-4" />}
                    </Button>
                  </div>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </div>
    </>
  );
}

