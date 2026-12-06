import { useEffect, useMemo, useState } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import {
  Archive,
  ArchiveRestore,
  Building2,
  Eye,
  QrCode,
  SlidersHorizontal,
  Plus,
  Search,
  Upload,
  UserPlus,
  UserCheck,
  Users,
} from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { cn } from "@/lib/utils";
import {
  GENDERS,
  YEARS,
  required,
  validEmail,
  validNumber,
  courseCodeError,
  subjectCodeError,
} from "@/lib/students";
import { useSemester } from "@/contexts/semesterContext";
import { useSectionData } from "@/hooks/useTracking";
import type { StudentListData, StudentRow } from "@/types/students";
import { DashboardLayout } from "@/components/DashboardLayout";
import { PageHeader } from "@/components/PageHeader";
import { ConfirmDialog } from "@/components/ConfirmDialog";
import { DataTablePagination } from "@/components/DataTablePagination";
import { StatCard } from "@/components/companies/parts";
import { EditableCell } from "@/components/tracking/EditableCell";
import { AddStudentPanel } from "@/components/students/AddStudentPanel";
import { AccountStateBadge } from "@/components/students/AccountStateBadge";
import { accountStateOf, notSetUp } from "@/lib/accountState";
import { contactsLineError, contactsOf, joinContacts } from "@/lib/contactNumbers";
import { StudentBulkBar } from "@/components/students/StudentBulkBar";
import { PendingRegistrationsTab } from "@/components/students/PendingRegistrationsTab";
import { CompanyInformationTable } from "@/components/company-info/CompanyInformationTable";
import { SelectCell } from "@/components/students/SelectCell";
import { StudentDrawer } from "@/components/students/StudentDrawer";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuCheckboxItem,
  DropdownMenuContent,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Input } from "@/components/ui/input";
import {
  NativeSelect,
  NativeSelectOption,
} from "@/components/ui/native-select";
import { Skeleton } from "@/components/ui/skeleton";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

const BASE = "/coordinator/student-management";

type StatusFilter = "active" | "archived" | "all";
type PlacementFilter = "all" | "placed" | "unplaced";
/** Batch 16: mga kalagayan ng account (ang Archived ay ang Status na Archived) */
type AccountFilter = "all" | "registered" | "imported" | "temporary" | "notsetup" | "expired" | "notregistered" | "disabled" | "pending";

const ACCOUNT_FILTERS: { value: AccountFilter; label: string }[] = [
  { value: "all", label: "Any account" },
  { value: "registered", label: "Registered" },
  { value: "imported", label: "Imported, first login pending" },
  { value: "temporary", label: "Temporary password" },
  { value: "notsetup", label: "Not set up yet" },
  { value: "expired", label: "Password expired" },
  { value: "notregistered", label: "Not registered" },
  { value: "disabled", label: "Disabled" },
  { value: "pending", label: "Registration pending" },
];

function accountFrom(v: string | null): AccountFilter {
  return ACCOUNT_FILTERS.some((o) => o.value === v) ? (v as AccountFilter) : "all";
}

const STATUS_OPTIONS: { value: StatusFilter; label: string }[] = [
  { value: "active", label: "Active" },
  { value: "archived", label: "Archived" },
  { value: "all", label: "All" },
];

const COL = {
  num: 48,
  number: 130,
  last: 160,
  first: 160,
  mi: 70,
  gender: 110,
  select: 40,
  course: 110,
  subject: 130,
  year: 120,
  email: 230,
  contact: 190,
  company: 220,
  status: 150,
  actions: 120,
} as const;

/** Batch 16: value ng filter para sa walang Subject code */
const NO_SUBJECT = "__none__";

/** Mga natatanging halaga (walang blangko), ayon sa abakada */
function distinct(values: (string | null | undefined)[]) {
  return [...new Set(values.map((v) => (v ?? "").trim()).filter(Boolean))].sort((a, b) => a.localeCompare(b));
}

const HEAD = "px-2";
const CELL = "whitespace-normal px-1 py-1 align-top";

type Field =
  | "studentNumber"
  | "lastname"
  | "firstname"
  | "middleInitial"
  | "gender"
  | "year"
  | "course"
  | "ojtSubjectCode"
  | "contact"
  | "contacts"
  | "email"
  | "birthday"
  | "address";

const FIELD_LABELS: Record<Field, string> = {
  studentNumber: "Student ID",
  lastname: "Last name",
  firstname: "First name",
  middleInitial: "Middle initial",
  gender: "Gender",
  year: "Year",
  course: "Course code",
  ojtSubjectCode: "Subject code",
  contact: "Contact",
  contacts: "Contact numbers",
  email: "Email",
  birthday: "Birthday",
  address: "Address",
};

function TabButton({
  active,
  onClick,
  children,
}: {
  active: boolean;
  onClick: () => void;
  children: React.ReactNode;
}) {
  return (
    <button
      type="button"
      role="tab"
      aria-selected={active}
      onClick={onClick}
      className={cn(
        "-mb-px inline-flex shrink-0 items-center gap-2 whitespace-nowrap border-b-2 px-3 py-2 text-sm font-medium transition-colors sm:px-4 pointer-coarse:py-3",
        active
          ? "border-primary text-foreground"
          : "border-transparent text-muted-foreground hover:text-foreground",
      )}
    >
      {children}
    </button>
  );
}

export default function Students() {
  const navigate = useNavigate();
  const { semesterId, semester, loaded, error: semesterError } = useSemester();
  const { data, error, loading, reload, update, refresh } =
    useSectionData<StudentListData>(BASE, semesterId);

  const [search, setSearch] = useState("");
  const [status, setStatus] = useState<StatusFilter>("active");
  const [year, setYear] = useState("");
  const [placement, setPlacement] = useState<PlacementFilter>("all");
  const [account, setAccount] = useState<AccountFilter>(() => accountFrom(new URLSearchParams(window.location.search).get("account")));
  // Batch 16: filter ayon sa Course code at Subject code
  const [courseFilter, setCourseFilter] = useState("");
  const [subjectFilter, setSubjectFilter] = useState("");
  // Batch 16: pinili para sa bulk (mga id; nananatili kahit lumipat ng pahina)
  const [selectedIds, setSelectedIds] = useState<Set<number>>(new Set());
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);

  const [showEmail, setShowEmail] = useState(false);
  const [showContact, setShowContact] = useState(false);
  // ?student=ID (hal. galing sa Dashboard) ay agad nagbubukas ng detalye ng student
  const [searchParams, setSearchParams] = useSearchParams();
  // ?tab=registrations (hal. galing sa notification) ay agad nagbubukas ng Pending registrations
  type StudentsTab = "students" | "registrations" | "company-info";
  const tabFrom = (v: string | null): StudentsTab =>
    v === "registrations" ? "registrations" : v === "company-info" ? "company-info" : "students";
  const [tab, setTabState] = useState<StudentsTab>(() => tabFrom(searchParams.get("tab")));
  /** Ang tab ay nasa URL din (Back/Forward, reload, link galing sa ibang page) */
  function setTab(next: StudentsTab) {
    setTabState(next);
    setSearchParams((prev) => {
      const p = new URLSearchParams(prev);
      if (next === "students") p.delete("tab");
      else p.set("tab", next);
      // Ang filter ng Company information (ci_*) ay para lang sa tab na iyon
      if (next !== "company-info") for (const k of [...p.keys()]) if (k.startsWith("ci_")) p.delete(k);
      return p;
    }, { replace: true });
  }
  // Kapag nasa page na at pinindot ulit ang notification
  const tabParam = searchParams.get("tab");
  const [seenTabParam, setSeenTabParam] = useState(tabParam);
  if (tabParam !== seenTabParam) {
    setSeenTabParam(tabParam);
    if (tabParam === "registrations" || tabParam === "company-info") setTabState(tabFrom(tabParam));
  }
  const [pendingCount, setPendingCount] = useState(0);
  const [adding, setAdding] = useState(false);
  const [viewId, setViewId] = useState<number | null>(() => {
    const fromLink = Number(searchParams.get("student"));
    return Number.isInteger(fromLink) && fromLink > 0 ? fromLink : null;
  });
  const [confirm, setConfirm] = useState<StudentRow | null>(null);
  const [confirming, setConfirming] = useState(false);
  // Lumang link ng notification: nasa Host Training Establishments na ang Student applicants
  useEffect(() => {
    try {
      if (
        new URLSearchParams(window.location.search).get("tab") ===
        "applications"
      ) {
        window.location.replace(
          "/coordinator/host-training-establishments?tab=applicants",
        );
      }
    } catch {
      /* walang gagawin */
    }
  }, []);
  const students = useMemo(() => data?.students ?? [], [data]);
  const q = search.trim().toLowerCase();

  const active = students.filter((s) => !s.archived);
  const placed = active.filter((s) => s.companyName).length;
  const archivedCount = students.length - active.length;
  const registered = active.filter((s) => s.registered).length;
  const minWidth = Object.entries(COL).reduce(
    (sum, [k, w]) =>
      (k === "email" && !showEmail) || (k === "contact" && !showContact)
        ? sum
        : sum + w,
    0,
  );

  const filtered = useMemo(() => {
    return students.filter((s) => {
      if (status === "active" && s.archived) return false;
      if (status === "archived" && !s.archived) return false;
      if (year && s.year !== year) return false;
      if (placement === "placed" && !s.companyName) return false;
      if (placement === "unplaced" && s.companyName) return false;
      if (courseFilter && (s.subjectCode ?? "").trim().toLowerCase() !== courseFilter.toLowerCase()) return false;
      if (subjectFilter === NO_SUBJECT && (s.ojtSubjectCode ?? "").trim()) return false;
      if (subjectFilter && subjectFilter !== NO_SUBJECT
        && (s.ojtSubjectCode ?? "").trim().toLowerCase() !== subjectFilter.toLowerCase()) return false;
      // Batch 14: Registered / Registration pending / Not registered
      const state = accountStateOf(s);
      if (account === "registered" && state !== "REGISTERED") return false;
      if (account === "imported" && state !== "IMPORTED") return false;
      if (account === "temporary" && state !== "TEMPORARY") return false;
      if (account === "notsetup" && !notSetUp(state)) return false;
      if (account === "expired" && state !== "EXPIRED") return false;
      if (account === "notregistered" && state !== "NOT_REGISTERED") return false;
      if (account === "disabled" && state !== "DISABLED") return false;
      if (account === "pending" && state !== "PENDING") return false;
      if (!q) return true;
      return [
        s.studentNumber,
        s.lastname,
        s.firstname,
        s.subjectCode,
        s.ojtSubjectCode,
        s.email,
        ...contactsOf(s),
        s.companyName,
        s.address,
      ]
        .filter(Boolean)
        .join(" ")
        .toLowerCase()
        .includes(q);
    });
  }, [students, status, year, placement, account, courseFilter, subjectFilter, q]);

  // Batch 16: mga Course code at Subject code na nasa semester (para sa filter)
  const courseCodes = useMemo(() => distinct(students.map((s) => s.subjectCode)), [students]);
  const subjectCodes = useMemo(() => distinct(students.map((s) => s.ojtSubjectCode)), [students]);
  const someWithoutSubject = students.some((s) => !(s.ojtSubjectCode ?? "").trim());
  const selectedRows = useMemo(() => students.filter((s) => selectedIds.has(s.id)), [students, selectedIds]);

  const totalPages = Math.max(1, Math.ceil(filtered.length / pageSize));
  const currentPage = Math.min(page, totalPages);
  const offset = (currentPage - 1) * pageSize;
  const pageRows = filtered.slice(offset, offset + pageSize);
  const pageAllSelected = pageRows.length > 0 && pageRows.every((s) => selectedIds.has(s.id));
  const allFilteredSelected = filtered.length > 0 && filtered.every((s) => selectedIds.has(s.id));

  function toggleSelect(id: number) {
    setSelectedIds((cur) => {
      const next = new Set(cur);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  function togglePage() {
    setSelectedIds((cur) => {
      const next = new Set(cur);
      for (const s of pageRows) {
        if (pageAllSelected) next.delete(s.id);
        else next.add(s.id);
      }
      return next;
    });
  }

  function replaceRow(row: StudentRow) {
    update((d) => ({
      ...d,
      students: d.students.map((s) => (s.id === row.id ? row : s)),
    }));
  }

  async function save(row: StudentRow, field: Field, value: string) {
    const res = await api.patch<StudentRow>(`${BASE}/${row.id}`, {
      field,
      value,
    });
    replaceRow(res.data);
    notify.success(
      `${FIELD_LABELS[field]} updated for ${row.firstname} ${row.lastname}.`,
    );
  }

  async function toggleArchive() {
    if (!confirm) return;
    const archived = !confirm.archived;
    setConfirming(true);
    try {
      const res = await api.patch<StudentRow>(
        `${BASE}/${confirm.id}/archive`,
        null,
        {
          params: { archived },
        },
      );
      replaceRow(res.data);
      notify.success(archived ? "Student archived." : "Student restored.");
      setConfirm(null);
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't update the student."));
    } finally {
      setConfirming(false);
    }
  }

  const noSemester = loaded && semesterId === null;
  const semesterName = semester?.semester ?? "";

  return (
    <DashboardLayout>
      <PageHeader
        title="Student Management"
        description={
          semesterName
            ? `Students of ${data?.programAbbreviation ?? "your program"} in ${semesterName}. Click any cell to edit.`
            : "Manage your students. Click any cell to edit."
        }
        actions={
          <div className="flex gap-2">
            <Button
              type="button"
              variant="outline"
              disabled={semesterId === null}
              onClick={() => setTab("registrations")}
            >
              <QrCode className="h-4 w-4" /> Registration link
            </Button>
            <Button
              type="button"
              variant="outline"
              disabled={semesterId === null}
              onClick={() => navigate("/coordinator/students/import")}
            >
              <Upload className="h-4 w-4" /> Import
            </Button>
            <Button
              type="button"
              disabled={semesterId === null}
              onClick={() => setAdding(true)}
            >
              <Plus className="h-4 w-4" /> Add student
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
          <div
            className="mb-5 flex gap-1 overflow-x-auto overscroll-x-contain border-b"
            role="tablist"
            aria-label="Student management sections"
          >
            <TabButton
              active={tab === "students"}
              onClick={() => setTab("students")}
            >
              <Users className="h-4 w-4" /> Students
            </TabButton>
            <TabButton
              active={tab === "registrations"}
              onClick={() => setTab("registrations")}
            >
              <UserPlus className="h-4 w-4" /> Pending registrations
              {pendingCount > 0 && (
                <span
                  className="rounded-full bg-amber-500 px-1.5 text-xs font-medium text-white"
                  aria-label={`${pendingCount} waiting`}
                >
                  {pendingCount}
                </span>
              )}
            </TabButton>
            <TabButton
              active={tab === "company-info"}
              onClick={() => setTab("company-info")}
            >
              <Building2 className="h-4 w-4" /> Company information
            </TabButton>
          </div>

          <div className={tab === "students" ? undefined : "hidden"}>
            <div className="mb-6 grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
              <StatCard
                icon={Users}
                label="Active students"
                value={String(active.length)}
              />
              <StatCard
                icon={UserCheck}
                label="Placed"
                value={`${placed}/${active.length}`}
                hint={`${active.length - placed} not placed yet`}
              />
              <StatCard
                icon={QrCode}
                label="Accounts"
                value={`${registered}/${active.length}`}
                hint={`${active.length - registered} not registered yet`}
              />
              <StatCard
                icon={Archive}
                label="Archived"
                value={String(archivedCount)}
              />
            </div>

            {adding && (
              <AddStudentPanel
                semesterId={semesterId}
                defaultCourse={data?.programAbbreviation}
                onClose={() => setAdding(false)}
                onCreated={(row) =>
                  update((d) => ({
                    ...d,
                    students: [...d.students, row].sort(
                      (a, b) =>
                        a.lastname.localeCompare(b.lastname) ||
                        a.firstname.localeCompare(b.firstname),
                    ),
                  }))
                }
              />
            )}

            <div className="mb-3 flex flex-wrap items-center justify-between gap-3">
              <div className="flex w-full flex-wrap items-center gap-2 sm:w-auto">
                <div className="relative w-full sm:w-auto">
                  <Search className="pointer-events-none absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" />
                  <Input
                    value={search}
                    onChange={(e) => {
                      setSearch(e.target.value);
                      setPage(1);
                    }}
                    placeholder="Search name, ID, code, email..."
                    aria-label="Search students"
                    className="w-full pl-8 sm:w-64"
                  />
                </div>
                <NativeSelect
                  aria-label="Filter by year"
                  value={year}
                  onChange={(e) => {
                    setYear(e.target.value);
                    setPage(1);
                  }}
                >
                  <NativeSelectOption value="">All years</NativeSelectOption>
                  {YEARS.map((y) => (
                    <NativeSelectOption key={y} value={y}>
                      {y}
                    </NativeSelectOption>
                  ))}
                </NativeSelect>
                <NativeSelect
                  aria-label="Filter by placement"
                  value={placement}
                  onChange={(e) => {
                    setPlacement(e.target.value as PlacementFilter);
                    setPage(1);
                  }}
                >
                  <NativeSelectOption value="all">
                    Any placement
                  </NativeSelectOption>
                  <NativeSelectOption value="placed">Placed</NativeSelectOption>
                  <NativeSelectOption value="unplaced">
                    Not placed
                  </NativeSelectOption>
                </NativeSelect>
                <NativeSelect
                  aria-label="Filter by account"
                  value={account}
                  onChange={(e) => {
                    setAccount(e.target.value as AccountFilter);
                    setPage(1);
                  }}
                >
                  {ACCOUNT_FILTERS.map((o) => (
                    <NativeSelectOption key={o.value} value={o.value}>
                      {o.label}
                    </NativeSelectOption>
                  ))}
                </NativeSelect>
                {courseCodes.length > 1 && (
                  <NativeSelect
                    aria-label="Filter by course code"
                    value={courseFilter}
                    onChange={(e) => {
                      setCourseFilter(e.target.value);
                      setPage(1);
                    }}
                  >
                    <NativeSelectOption value="">All course codes</NativeSelectOption>
                    {courseCodes.map((c) => (
                      <NativeSelectOption key={c} value={c}>{c}</NativeSelectOption>
                    ))}
                  </NativeSelect>
                )}
                {(subjectCodes.length > 0 || subjectFilter) && (
                  <NativeSelect
                    aria-label="Filter by subject code"
                    value={subjectFilter}
                    onChange={(e) => {
                      setSubjectFilter(e.target.value);
                      setPage(1);
                    }}
                  >
                    <NativeSelectOption value="">All subject codes</NativeSelectOption>
                    {subjectCodes.map((c) => (
                      <NativeSelectOption key={c} value={c}>{c}</NativeSelectOption>
                    ))}
                    {someWithoutSubject && <NativeSelectOption value={NO_SUBJECT}>No subject code</NativeSelectOption>}
                  </NativeSelect>
                )}
              </div>
              <div className="flex items-center gap-1">
                <DropdownMenu>
                  <DropdownMenuTrigger
                    render={
                      <Button type="button" size="sm" variant="outline" />
                    }
                  >
                    <SlidersHorizontal className="h-4 w-4" /> Columns
                  </DropdownMenuTrigger>
                  <DropdownMenuContent align="end">
                    <DropdownMenuCheckboxItem
                      checked={showEmail}
                      onCheckedChange={(v) => setShowEmail(v === true)}
                    >
                      Email
                    </DropdownMenuCheckboxItem>
                    <DropdownMenuCheckboxItem
                      checked={showContact}
                      onCheckedChange={(v) => setShowContact(v === true)}
                    >
                      Contact
                    </DropdownMenuCheckboxItem>
                  </DropdownMenuContent>
                </DropdownMenu>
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
                {Array.from({ length: 6 }).map((_, i) => (
                  <Skeleton key={i} className="h-10 w-full" />
                ))}
              </div>
            )}

            {!loading && data && (
              <>
                {filtered.length === 0 ? (
                  <p className="rounded-xl border bg-card py-16 text-center text-sm text-muted-foreground">
                    {students.length === 0
                      ? "No students yet. Share your registration link, or add a student."
                      : "No students match your filters."}
                  </p>
                ) : (
                  <>
                  {pageAllSelected && !allFilteredSelected && (
                    <p className="mb-2 rounded-lg border bg-muted/40 p-2 text-sm">
                      All {pageRows.length} on this page are selected.{" "}
                      <button
                        type="button"
                        className="text-primary underline underline-offset-2"
                        onClick={() => setSelectedIds(new Set(filtered.map((s) => s.id)))}
                      >
                        Select all {filtered.length} matching this filter
                      </button>
                    </p>
                  )}
                  <div className="overflow-x-auto overscroll-x-contain rounded-xl border bg-card">
                    <Table style={{ minWidth }}>
                      <TableHeader>
                        <TableRow>
                          <TableHead className={HEAD} style={{ width: COL.select }}>
                            <input
                              type="checkbox"
                              className="h-4 w-4 accent-primary"
                              aria-label="Select all on this page"
                              checked={pageAllSelected}
                              onChange={togglePage}
                            />
                          </TableHead>
                          <TableHead
                            className={HEAD}
                            style={{ width: COL.num }}
                          >
                            No.
                          </TableHead>
                          <TableHead
                            className={HEAD}
                            style={{ width: COL.number }}
                          >
                            Student ID
                          </TableHead>
                          <TableHead
                            className={HEAD}
                            style={{ width: COL.last }}
                          >
                            Last name
                          </TableHead>
                          <TableHead
                            className={HEAD}
                            style={{ width: COL.first }}
                          >
                            First name
                          </TableHead>
                          <TableHead className={HEAD} style={{ width: COL.mi }}>
                            MI
                          </TableHead>
                          <TableHead
                            className={HEAD}
                            style={{ width: COL.gender }}
                          >
                            Gender
                          </TableHead>
                          <TableHead
                            className={HEAD}
                            style={{ width: COL.course }}
                          >
                            Course code
                          </TableHead>
                          <TableHead
                            className={HEAD}
                            style={{ width: COL.subject }}
                          >
                            Subject code
                          </TableHead>
                          <TableHead
                            className={HEAD}
                            style={{ width: COL.year }}
                          >
                            Year
                          </TableHead>
                          {showEmail && (
                            <TableHead
                              className={HEAD}
                              style={{ width: COL.email }}
                            >
                              Email
                            </TableHead>
                          )}
                          {showContact && (
                            <TableHead
                              className={HEAD}
                              style={{ width: COL.contact }}
                            >
                              Contact
                            </TableHead>
                          )}
                          <TableHead
                            className={HEAD}
                            style={{ width: COL.company }}
                          >
                            Company
                          </TableHead>
                          <TableHead
                            className={HEAD}
                            style={{ width: COL.status }}
                          >
                            Status
                          </TableHead>
                          <TableHead
                            className={cn(HEAD, "text-right")}
                            style={{ width: COL.actions }}
                          >
                            Actions
                          </TableHead>
                        </TableRow>
                      </TableHeader>
                      <TableBody>
                        {pageRows.map((s, i) => (
                          <TableRow
                            key={s.id}
                            className={cn(s.archived && "opacity-60")}
                            data-state={selectedIds.has(s.id) ? "selected" : undefined}
                          >
                            <TableCell className="px-2 py-2 align-top">
                              <input
                                type="checkbox"
                                className="h-4 w-4 accent-primary"
                                aria-label={`Select ${s.firstname} ${s.lastname}`}
                                checked={selectedIds.has(s.id)}
                                onChange={() => toggleSelect(s.id)}
                              />
                            </TableCell>
                            <TableCell className="px-2 py-2 align-top text-muted-foreground">
                              {offset + i + 1}
                            </TableCell>
                            <TableCell className={CELL}>
                              <EditableCell
                                value={s.studentNumber}
                                label="Student number"
                                maxLength={50}
                                validate={(v) => validNumber(v)}
                                onSave={(v) => save(s, "studentNumber", v)}
                              />
                            </TableCell>
                            <TableCell className={CELL}>
                              <EditableCell
                                value={s.lastname}
                                label="Last name"
                                maxLength={100}
                                validate={required("Last name")}
                                onSave={(v) => save(s, "lastname", v)}
                              />
                            </TableCell>
                            <TableCell className={CELL}>
                              <EditableCell
                                value={s.firstname}
                                label="First name"
                                maxLength={100}
                                validate={required("First name")}
                                onSave={(v) => save(s, "firstname", v)}
                              />
                            </TableCell>
                            <TableCell className={CELL}>
                              <EditableCell
                                value={s.middleInitial}
                                label="Middle initial"
                                maxLength={3}
                                onSave={(v) => save(s, "middleInitial", v)}
                              />
                            </TableCell>
                            <TableCell className={CELL}>
                              <SelectCell
                                value={s.gender}
                                label="Gender"
                                options={GENDERS}
                                onSave={(v) => save(s, "gender", v)}
                              />
                            </TableCell>
                            <TableCell className={CELL}>
                              <EditableCell
                                value={s.subjectCode}
                                label="Course code"
                                maxLength={50}
                                validate={(v) => required("Course code")(v) ?? courseCodeError(v)}
                                onSave={(v) => save(s, "course", v)}
                              />
                            </TableCell>
                            <TableCell className={CELL}>
                              <EditableCell
                                value={s.ojtSubjectCode ?? null}
                                label="Subject code"
                                maxLength={50}
                                validate={subjectCodeError}
                                onSave={(v) => save(s, "ojtSubjectCode", v)}
                              />
                            </TableCell>
                            <TableCell className={CELL}>
                              <SelectCell
                                value={s.year}
                                label="Year"
                                options={YEARS}
                                onSave={(v) => save(s, "year", v)}
                              />
                            </TableCell>
                            {showEmail && (
                              <TableCell className={CELL}>
                                <EditableCell
                                  value={s.email}
                                  label="Email"
                                  maxLength={255}
                                  validate={validEmail}
                                  onSave={(v) => save(s, "email", v)}
                                />
                              </TableCell>
                            )}
                            {showContact && (
                              <TableCell className={CELL}>
                                <EditableCell
                                  value={joinContacts(contactsOf(s))}
                                  label="Contact numbers"
                                  placeholder="Separate numbers with /"
                                  maxLength={1300}
                                  validate={(v) => contactsLineError(v)}
                                  onSave={(v) => save(s, "contacts", v)}
                                />
                              </TableCell>
                            )}
                            <TableCell className="px-3 py-2 align-top text-sm">
                              {s.companyName ? (
                                <>
                                  <div>{s.companyName}</div>
                                  {s.departmentName && (
                                    <div className="text-xs text-muted-foreground">
                                      {s.departmentName}
                                    </div>
                                  )}
                                </>
                              ) : (
                                <span className="text-muted-foreground">
                                  Not placed
                                </span>
                              )}
                            </TableCell>
                            <TableCell className="px-3 py-2 align-top text-sm">
                              <div>{s.status}</div>
                              <AccountStateBadge state={accountStateOf(s)} showRegistered className="mt-1" />
                            </TableCell>
                            <TableCell className="px-2 py-2 text-right align-top">
                              <div className="flex justify-end gap-1">
                                <Button
                                  type="button"
                                  variant="ghost"
                                  size="icon"
                                  aria-label="View profile"
                                  title="View profile"
                                  onClick={() => setViewId(s.id)}
                                >
                                  <Eye className="h-4 w-4" />
                                </Button>
                                <Button
                                  type="button"
                                  variant="ghost"
                                  size="icon"
                                  aria-label={
                                    s.archived ? "Restore" : "Archive"
                                  }
                                  title={s.archived ? "Restore" : "Archive"}
                                  onClick={() => setConfirm(s)}
                                >
                                  {s.archived ? (
                                    <ArchiveRestore className="h-4 w-4" />
                                  ) : (
                                    <Archive className="h-4 w-4" />
                                  )}
                                </Button>
                              </div>
                            </TableCell>
                          </TableRow>
                        ))}
                      </TableBody>
                    </Table>
                  </div>
                  </>
                )}

                <StudentBulkBar
                  selected={selectedRows}
                  onClear={() => setSelectedIds(new Set())}
                  onDone={() => {
                    setSelectedIds(new Set());
                    reload();
                  }}
                />

                {filtered.length > 0 && (
                  <div className="mt-3 rounded-xl border bg-card">
                    <DataTablePagination
                      page={currentPage}
                      pageSize={pageSize}
                      total={filtered.length}
                      pageSizeOptions={[10, 20, 50]}
                      onPageChange={setPage}
                      onPageSizeChange={(size) => {
                        setPageSize(size);
                        setPage(1);
                      }}
                    />
                  </div>
                )}
              </>
            )}
          </div>

          {tab === "company-info" && (
            <CompanyInformationTable key={semesterId} semesterId={semesterId} placement="students" onChanged={() => void refresh()} />
          )}

          <div className={tab === "registrations" ? undefined : "hidden"}>
            <PendingRegistrationsTab
              key={semesterId}
              semesterId={semesterId}
              visible={tab === "registrations"}
              onPendingChange={setPendingCount}
              onVerified={() => void refresh()}
            />
          </div>
        </>
      )}

      <StudentDrawer
        studentId={viewId}
        onClose={() => {
          setViewId(null);
          if (searchParams.has("student")) {
            const next = new URLSearchParams(searchParams);
            next.delete("student");
            setSearchParams(next, { replace: true });
          }
        }}
        onRowChange={replaceRow}
      />

      <ConfirmDialog
        open={confirm !== null}
        title={
          confirm?.archived ? "Restore this student?" : "Archive this student?"
        }
        description={
          confirm?.archived
            ? `${confirm?.firstname} ${confirm?.lastname} will show up in your active list again.`
            : `${confirm?.firstname} ${confirm?.lastname} will be hidden from your active lists. You can restore them any time.`
        }
        confirmLabel={confirm?.archived ? "Restore" : "Archive"}
        loading={confirming}
        onConfirm={() => void toggleArchive()}
        onCancel={() => setConfirm(null)}
      />
    </DashboardLayout>
  );
}
