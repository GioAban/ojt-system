import type { AddressInput } from "@/lib/address";
import { useEffect, useMemo, useState } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import {
  Archive,
  Building2,
  Hourglass,
  KeyRound,
  TriangleAlert,
  Plus,
  Search,
  Upload,
  UserCheck,
  Users,
} from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { cn } from "@/lib/utils";
import { useStudentFilters } from "@/hooks/useStudentFilters";
import { NoStudentsMatch, StudentFilterSelects } from "@/components/students/StudentFilterSelects";
import { filterKey, keepShown, matchesStudentFilters, shownSelected } from "@/lib/studentFilters";
import { YEARS } from "@/lib/students";
import { useSemester } from "@/contexts/semesterContext";
import { useSectionData } from "@/hooks/useTracking";
import type { StudentListData, StudentRow } from "@/types/students";
import { DashboardLayout } from "@/components/DashboardLayout";
import { PageHeader } from "@/components/PageHeader";
import { ConfirmDialog } from "@/components/ConfirmDialog";
import { DataTablePagination } from "@/components/DataTablePagination";
import { StatCard } from "@/components/companies/parts";
import { AddStudentPanel } from "@/components/students/AddStudentPanel";
import { accountStateOf, notSetUp, waitingVerification } from "@/lib/accountState";
import { matchesWaiting } from "@/lib/verification";
import { useVerificationSettings } from "@/hooks/useVerificationSettings";
import { StudentBulkBar } from "@/components/students/StudentBulkBar";
import { CompanyInformationTable } from "@/components/company-info/CompanyInformationTable";
import { StudentsTable, type StudentField } from "@/components/students/StudentsTable";
import {
  STUDENT_DEFAULT_HIDDEN, STUDENT_DEFAULT_SORT, STUDENT_GROUPS, STUDENT_SORT_FIELDS, STUDENT_STORAGE_KEY,
  studentColumn, studentSettingsColumns,
} from "@/components/students/listColumns";
import { exportBody, matchesSearch, mergeRow, sortStudents, visibleColumns } from "@/lib/studentsList";
import { useHiddenColumns } from "@/components/tracking/ColumnsMenu";
import { useTableView } from "@/hooks/useTableView";
import { TableSettings } from "@/components/table/TableSettings";
import { ExportMenu } from "@/components/table/ExportMenu";
import { patchRequiredHours } from "@/components/company-info/api";
import { downloadPost } from "@/lib/download";
import { OLD_APPLICANTS_TARGET, oldApplicantsTab } from "@/lib/applicationsRemoved";
import { useConnection } from "@/offline/connection";
import { StudentDrawer } from "@/components/students/StudentDrawer";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  NativeSelect,
  NativeSelectOption,
} from "@/components/ui/native-select";
import { Skeleton } from "@/components/ui/skeleton";
import { ARCHIVED_TOOLTIP } from "@/lib/archivedSemester";

const BASE = "/coordinator/student-management";

type StatusFilter = "active" | "archived" | "all";
type PlacementFilter = "all" | "placed" | "unplaced";
/** Batch 16: mga kalagayan ng account (ang Archived ay ang Status na Archived) */
type AccountFilter = "all" | "registered" | "imported" | "temporary" | "notsetup" | "expired" | "notregistered" | "disabled"
  /** Batch 22: tapos na ang setup, naghihintay ng verification (pareho, email, o ikaw) */
  | "waiting" | "waitingemail" | "waitingyou";

const ACCOUNT_FILTERS: { value: AccountFilter; label: string }[] = [
  { value: "all", label: "Any account" },
  { value: "registered", label: "Registered" },
  { value: "imported", label: "Imported, first login pending" },
  { value: "temporary", label: "Temporary password" },
  { value: "notsetup", label: "Not set up yet" },
  { value: "expired", label: "Password expired" },
  { value: "notregistered", label: "Not registered" },
  { value: "disabled", label: "Disabled" },
  { value: "waiting", label: "Waiting for verification" },
  { value: "waitingemail", label: "Waiting for email verification" },
  { value: "waitingyou", label: "Waiting for your verification" },
];

function placementFrom(v: string | null): PlacementFilter {
  return v === "placed" || v === "unplaced" ? v : "all";
}

function accountFrom(v: string | null): AccountFilter {
  return ACCOUNT_FILTERS.some((o) => o.value === v) ? (v as AccountFilter) : "all";
}

const STATUS_OPTIONS: { value: StatusFilter; label: string }[] = [
  { value: "active", label: "Active" },
  { value: "archived", label: "Archived" },
  { value: "all", label: "All" },
];

/** Mga natatanging halaga (walang blangko), ayon sa abakada */
function distinct(values: (string | null | undefined)[]) {
  return [...new Set(values.map((v) => (v ?? "").trim()).filter(Boolean))].sort((a, b) => a.localeCompare(b));
}

const FIELD_LABELS: Record<StudentField, string> = {
  studentNumber: "Student ID",
  lastname: "Last name",
  firstname: "First name",
  middleInitial: "Middle initial",
  gender: "Sex at birth",
  year: "Year",
  course: "Course",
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
  // Batch 24: readOnly = naka-archive ang semester (nakikita, hindi mababago)
  const { semesterId, semester, loaded, error: semesterError, readOnly } = useSemester();
  const { data, error, loading, reload, update, refresh } =
    useSectionData<StudentListData>(BASE, semesterId);

  const [search, setSearch] = useState("");
  const [status, setStatus] = useState<StatusFilter>("active");
  const [year, setYear] = useState("");
  // Batch 19: ?placement=unplaced (galing sa abiso na naisara ang mga application)
  const [placement, setPlacement] = useState<PlacementFilter>(() => placementFrom(new URLSearchParams(window.location.search).get("placement")));
  const [account, setAccount] = useState<AccountFilter>(() => accountFrom(new URLSearchParams(window.location.search).get("account")));
  // Batch 16: filter ayon sa Course code (ang Subject code at Sex at birth ay nasa useStudentFilters)
  const [courseFilter, setCourseFilter] = useState("");
  // Batch 16: pinili para sa bulk (mga id; nananatili kahit lumipat ng pahina)
  const [selectedIds, setSelectedIds] = useState<Set<number>>(new Set());
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);

  // Batch 18: Advanced settings (mga column at ayos), naaalala kada coordinator sa browser na ito
  const columns = useHiddenColumns(STUDENT_STORAGE_KEY, STUDENT_DEFAULT_HIDDEN);
  const view = useTableView({
    storageKey: STUDENT_STORAGE_KEY, urlPrefix: "st_", sortFields: STUDENT_SORT_FIELDS,
    defaultSort: STUDENT_DEFAULT_SORT, groups: STUDENT_GROUPS,
  });
  const shown = visibleColumns(columns.hidden);
  const shownKey = shown.join(",");
  const { online } = useConnection();
  // ?student=ID (hal. galing sa Dashboard) ay agad nagbubukas ng detalye ng student
  const [searchParams, setSearchParams] = useSearchParams();
  // Batch 16: wala na ang Registrations tab; ang lumang ?tab=registrations ay bumabalik sa Students
  type StudentsTab = "students" | "company-info";
  const tabFrom = (v: string | null): StudentsTab => (v === "company-info" ? "company-info" : "students");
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
    setTabState(tabFrom(tabParam));
  }
  const [adding, setAdding] = useState(false);
  const [viewId, setViewId] = useState<number | null>(() => {
    const fromLink = Number(searchParams.get("student"));
    return Number.isInteger(fromLink) && fromLink > 0 ? fromLink : null;
  });
  const [confirm, setConfirm] = useState<StudentRow | null>(null);
  const [confirming, setConfirming] = useState(false);
  // Batch 19: lumang link ng notification (?tab=applications): wala nang Student applicants;
  // ang Students list na naka-filter sa hindi pa naka-place
  useEffect(() => {
    try {
      if (oldApplicantsTab(new URLSearchParams(window.location.search).get("tab"))) {
        window.location.replace(OLD_APPLICANTS_TARGET);
      }
    } catch {
      /* walang gagawin */
    }
  }, []);
  const students = useMemo(() => data?.students ?? [], [data]);
  // Subject code at Sex at birth (iisa sa lahat ng listahan); bumabalik sa "All" kapag nagpalit ng semester
  const studentFilters = useStudentFilters(students, String(semesterId));
  const studentFilterValue = studentFilters.filters;
  const q = search.trim().toLowerCase();

  const active = students.filter((s) => !s.archived);
  const placed = active.filter((s) => s.companyName).length;
  const archivedCount = students.length - active.length;
  // Batch 16: "set up" = Registered (sariling password na); ang Imported ay may login pero hindi pa naka-set up
  const registered = active.filter((s) => accountStateOf(s) === "REGISTERED").length;
  // kapareho ng filter na "Not set up yet" at ng To do sa Dashboard
  const waitingSetup = active.filter((s) => notSetUp(accountStateOf(s))).length;
  // Batch 22: tapos na ang setup, naghihintay ng verification (hiwalay sa "not set up yet")
  const waitingVerify = active.filter((s) => waitingVerification(accountStateOf(s))).length;
  const verifySettings = useVerificationSettings().settings;
  const mailLimited = verifySettings?.mode === "EMAIL" && verifySettings.mail.limited === "YES";
  const filtered = useMemo(() => {
    return students.filter((s) => {
      if (status === "active" && s.archived) return false;
      if (status === "archived" && !s.archived) return false;
      if (year && s.year !== year) return false;
      if (placement === "placed" && !s.companyName) return false;
      if (placement === "unplaced" && s.companyName) return false;
      // Batch 16: ayon sa badge (Student.accountDisplay)
      if (courseFilter && (s.subjectCode ?? "").trim().toLowerCase() !== courseFilter.toLowerCase()) return false;
      if (!matchesStudentFilters(s, studentFilterValue)) return false;
      const state = accountStateOf(s);
      if (account === "registered" && state !== "REGISTERED") return false;
      if (account === "imported" && state !== "IMPORTED") return false;
      if (account === "temporary" && state !== "TEMPORARY") return false;
      if (account === "notsetup" && !notSetUp(state)) return false;
      if (account === "expired" && state !== "EXPIRED") return false;
      if (account === "notregistered" && state !== "NOT_REGISTERED") return false;
      if (account === "disabled" && state !== "DISABLED") return false;
      if ((account === "waiting" || account === "waitingemail" || account === "waitingyou") && !matchesWaiting(account, state)) return false;
      // Batch 18: ang dating mga field, at ang teksto ng mga nakikitang column
      return matchesSearch(s, q, shownKey.split(",") as typeof shown);
    });
  }, [students, status, year, placement, account, courseFilter, studentFilterValue, q, shownKey]);
  // Kapag nagbago ang Subject code o Sex at birth: ang mga natago ay inaalis sa pagpili (hindi sila mababago)
  const studentFiltersKey = filterKey(studentFilterValue);
  const [prevFiltersKey, setPrevFiltersKey] = useState(studentFiltersKey);
  if (prevFiltersKey !== studentFiltersKey) {
    setPrevFiltersKey(studentFiltersKey);
    setSelectedIds((cur) => keepShown(cur, filtered.map((s) => s.id)));
  }
  /** Ibinabalik ang lahat ng filter at ang search sa simula */
  function clearFilters() {
    setSearch("");
    setStatus("active");
    setYear("");
    setPlacement("all");
    setAccount("all");
    setCourseFilter("");
    studentFilters.clear();
    setPage(1);
  }
  // Batch 18: ayon sa piniling ayos (default: apelyido, saka pangalan, gaya ng dati)
  const sorted = useMemo(() => sortStudents(filtered, view.sort), [filtered, view.sort]);

  // Batch 16: mga Course code at Subject code na nasa semester (para sa filter)
  const courseCodes = useMemo(() => distinct(students.map((s) => s.subjectCode)), [students]);
  // Ang bulk ay para lang sa napili na nakikita sa kasalukuyang filter
  const selectedRows = useMemo(() => {
    const ids = new Set(shownSelected(selectedIds, filtered.map((s) => s.id)));
    return filtered.filter((s) => ids.has(s.id));
  }, [filtered, selectedIds]);

  const totalPages = Math.max(1, Math.ceil(filtered.length / pageSize));
  const currentPage = Math.min(page, totalPages);
  const offset = (currentPage - 1) * pageSize;
  const pageRows = sorted.slice(offset, offset + pageSize);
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
      // Batch 18: walang requirements ang sagot ng isang edit; pinapanatili ang dati
      students: d.students.map((s) => (s.id === row.id ? mergeRow(s, row) : s)),
    }));
  }

  /** Batch 18: required hours sa iisang service ng Batch 13 (custom o balik sa program, may log) */
  async function saveRequiredHours(row: StudentRow, hours: number | null, previous: number | null) {
    const res = await patchRequiredHours(row.id, hours, previous);
    update((d) => ({
      ...d,
      students: d.students.map((s) => {
        if (s.id !== row.id) return s;
        const required = res.hours;
        const rendered = s.renderedHours ?? 0;
        const progress = required && required > 0 ? Math.round((Math.min(rendered, required) / required) * 1000) / 10 : null;
        return { ...s, requiredHours: required, requiredSource: res.source, programHours: res.programHours, hoursProgress: progress };
      }),
    }));
  }

  /** Batch 18: Excel o CSV ng mga tumutugma sa filter, sa ayos sa screen (ginagawa sa server) */
  async function exportList(kind: "xlsx" | "csv" | "csv-all") {
    if (semesterId === null) return;
    const format = kind === "xlsx" ? "xlsx" : "csv";
    await downloadPost(`${BASE}/export`, exportBody(semesterId, sorted, shown, kind === "csv-all", format), `students.${format}`);
  }

  /** Batch 29: ang address form ng student (dialog sa table) */
  async function saveAddress(row: StudentRow, payload: { address: string | null; addressParts: AddressInput | null; previous: string }) {
    const res = await api.patch<StudentRow>(`${BASE}/${row.id}/address`, payload);
    replaceRow(res.data);
    notify.success(`Address updated for ${row.firstname} ${row.lastname}.`);
  }

  async function save(row: StudentRow, field: StudentField, value: string) {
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
              disabled={semesterId === null || readOnly}
              title={readOnly ? ARCHIVED_TOOLTIP : undefined}
              onClick={() => navigate("/coordinator/students/import")}
            >
              <Upload className="h-4 w-4" /> Import
            </Button>
            <Button
              type="button"
              disabled={semesterId === null || readOnly}
              title={readOnly ? ARCHIVED_TOOLTIP : undefined}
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
                icon={KeyRound}
                label="Accounts set up"
                value={`${registered}/${active.length}`}
                hint={`${waitingSetup} not set up yet${waitingVerify > 0 ? ` · ${waitingVerify} waiting` : ""}`}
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
                    aria-label="Filter by course"
                    value={courseFilter}
                    onChange={(e) => {
                      setCourseFilter(e.target.value);
                      setPage(1);
                    }}
                  >
                    <NativeSelectOption value="">All courses</NativeSelectOption>
                    {courseCodes.map((c) => (
                      <NativeSelectOption key={c} value={c}>{c}</NativeSelectOption>
                    ))}
                  </NativeSelect>
                )}
                <StudentFilterSelects
                  value={studentFilterValue}
                  options={studentFilters.options}
                  onChange={(next) => {
                    studentFilters.setFilters(next);
                    setPage(1);
                  }}
                />
              </div>
              <div className="flex flex-wrap items-center gap-1">
                <TableSettings
                  columns={studentSettingsColumns()}
                  hidden={columns.hidden}
                  onToggle={columns.toggle}
                  onReset={() => { columns.setHidden(STUDENT_DEFAULT_HIDDEN); view.reset(); }}
                  sortOptions={STUDENT_SORT_FIELDS.map((k) => ({ key: k, label: studentColumn(k)?.label ?? k }))}
                  sort={view.sort}
                  onSortChange={view.setSort}
                />
                <ExportMenu
                  disabled={!online || sorted.length === 0}
                  disabledReason={!online ? "Needs a connection" : "Nothing to export"}
                  onExport={exportList}
                />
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

            {/* Batch 22: mabilis na filter ng naghihintay ng verification, at babala kapag limitado ang email */}
            {(waitingVerify > 0 || account === "waiting") && (
              <div className="mb-3 flex flex-wrap items-center gap-2">
                <button type="button" aria-pressed={account === "waiting"}
                  onClick={() => { setAccount(account === "waiting" ? "all" : "waiting"); setPage(1); }}
                  className={cn("inline-flex min-h-9 items-center gap-1.5 rounded-full border px-3 text-sm font-medium transition-colors",
                    account === "waiting" ? "border-primary bg-primary text-primary-foreground" : "bg-card hover:bg-muted")}>
                  <Hourglass className="h-4 w-4" aria-hidden />
                  Waiting for verification ({waitingVerify})
                </button>
              </div>
            )}
            {mailLimited && (account === "waiting" || account === "waitingemail" || waitingVerify > 0) && (
              <Alert className="mb-3">
                <TriangleAlert aria-hidden />
                <AlertDescription>
                  Email delivery is limited right now. Some students may not get the link. You can verify them yourself.
                </AlertDescription>
              </Alert>
            )}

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
                  students.length === 0 ? (
                    <p className="rounded-xl border bg-card py-16 text-center text-sm text-muted-foreground">
                      No students yet. Import your class list, or add a student.
                    </p>
                  ) : (
                    <NoStudentsMatch onClear={clearFilters} className="rounded-xl border bg-card py-16" />
                  )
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
                  <StudentsTable
                    rows={pageRows}
                    offset={offset}
                    columns={shown}
                    hidden={columns.hidden}
                    view={view}
                    selectedIds={selectedIds}
                    pageAllSelected={pageAllSelected}
                    onToggleSelect={toggleSelect}
                    onTogglePage={togglePage}
                    onSave={save}
                    onSaveAddress={saveAddress}
                    onRequiredHours={saveRequiredHours}
                    onView={setViewId}
                    onArchive={setConfirm}
                  />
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
