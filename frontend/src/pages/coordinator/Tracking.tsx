import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { DepartmentLabel } from "@/components/companies/DepartmentLabel";
import { useLocation, useSearchParams } from "react-router-dom";
import {
  CircleCheck,
  CircleDashed,
  CircleX,
  Clock,
  Plus,
  Rows3,
  Search,
} from "lucide-react";
import api from "@/lib/api";
import { ConfirmDialog } from "@/components/ConfirmDialog";
import { formatLongDate, todayIso } from "@/lib/dates";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { cn } from "@/lib/utils";
import { useSectionData, useSemesterSelection } from "@/hooks/useTracking";
import { useTrackingFilters } from "@/hooks/useTrackingFilters";
import { NoStudentsMatch } from "@/components/students/StudentFilterSelects";
import { TrackingFilterBar, type StatusScope } from "@/components/tracking/TrackingFilterBar";
import {
  matchesTrackingFilters,
  NO_TRACKING_FILTERS,
  trackingFilterKey,
  type StatusSource,
  type TrackingFilterValue,
} from "@/lib/trackingFilters";
import { readNumber, readParam, readText, useUrlState } from "@/hooks/useTrackingUrlState";
import type {
  EmployabilityLevel,
  EvaluationKey,
  JobRelated,
  RequirementType,
  TrackingData,
  TrackingRequirement,
  TrackingStatus,
  TrackingStudent,
} from "@/types/tracking";
import { DashboardLayout } from "@/components/DashboardLayout";
import { PageHeader } from "@/components/PageHeader";
import { DataTablePagination } from "@/components/DataTablePagination";
import { AddRequirementDialog } from "@/components/tracking/AddRequirementDialog";
import { AssignCompanyDialog } from "@/components/tracking/AssignCompanyDialog";
import {
  ChoiceCell,
  type ChoiceOption,
} from "@/components/tracking/ChoiceCell";
import { CompanyCell } from "@/components/tracking/CompanyCell";
import { CompleteOjtDialog } from "@/components/tracking/CompleteOjtDialog";
import { CompletionCell } from "@/components/tracking/CompletionCell";
import { DateCell } from "@/components/tracking/DateCell";
import { DeployDialog } from "@/components/tracking/DeployDialog";
import { DeployedOnCell, TrainingPeriodCell } from "@/components/tracking/DeploymentCells";
import { TrainingPeriodDialog } from "@/components/tracking/TrainingPeriodDialog";
import { DtrPanel } from "@/components/tracking/DtrPanel";
import { EvaluationPanel } from "@/components/tracking/EvaluationPanel";
import { MoaCell, type MoaValue } from "@/components/tracking/MoaCell";
import {
  PLACEMENT_OPTIONS,
  PlacementStatusCell,
  type PlacementKey,
} from "@/components/tracking/PlacementStatusCell";
import { ReviewDialog } from "@/components/tracking/ReviewDialog";
import { ReviewStatusCell } from "@/components/tracking/ReviewStatusCell";
import { NotRequiredCell } from "@/components/tracking/NotRequiredCell";
import { NOT_REQUIRED_CONFIG } from "@/components/tracking/statusConfig";
import { NOT_REQUIRED, audienceBadge, hasLiveStatus } from "@/lib/audience";
import { StudentSummarySheet } from "@/components/students/StudentSummarySheet";
import { CompanyInformationTable } from "@/components/company-info/CompanyInformationTable";
import {
  SELECT_COL,
  STUDENT_COLS_WIDTH,
  StudentCells,
  StudentColGroup,
  StudentHeadCells,
  formatStudentName,
} from "@/components/tracking/StudentColumns";
import { courseLine } from "@/lib/courseLine";
import { ColumnsMenu, useHiddenColumns } from "@/components/tracking/ColumnsMenu";
import { TrackingCards } from "@/components/tracking/TrackingCards";
import { ScrollShadow, SummaryStrip } from "@/components/tracking/TrackingLayout";
import { HeaderLink } from "@/components/tracking/HeaderLink";
import { WeeklyPanel } from "@/components/tracking/WeeklyPanel";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import { Tabs, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { RequirementsBulkActions } from "@/components/tracking/BulkActions";
import { useRowSelection } from "@/hooks/useRowSelection";
import { ARCHIVED_TOOLTIP } from "@/lib/archivedSemester";
import { useSemesterReadOnly } from "@/hooks/useSemesterReadOnly";

type View = "requirements" | "weekly" | "dtr" | "midterm" | "final";
type EmploymentField = "hiredDate" | "jobRelated" | "employabilityLevel";
type PlacementFilter = "all" | "with" | "without";
type OjtFilter = "all" | "completed" | "pending";
type NeedFilter = "all" | "checking" | "invalid";
type Density = "comfortable" | "compact";

/** Batch 21: hindi para sa student ang requirement (N/A) */
function isNotRequired(s: TrackingStudent, requirementId: number) {
  return s.notRequired?.includes(requirementId) ?? false;
}

/** May requirement ba ng student na nasa status na ito (hindi kasama ang N/A) */
function hasStatus(s: TrackingStudent, status: TrackingStatus) {
  return hasLiveStatus(s.statuses, s.notRequired, status);
}

// Dito lumalabas ang Weekly reports at DTR (gawing "post" para ilipat sa Post-deployment)
const REPORTS_TAB: RequirementType = "pre";

// Mga tab na may MOA, Company, at Department columns
const PLACEMENT_TYPES: RequirementType[] = ["initial"];

// Mga tab na may OJT status at ang hating Employment/Prediction columns
const COMPLETION_TYPES: RequirementType[] = ["post"];

const VIEWS: { value: View; label: string }[] = [
  { value: "requirements", label: "Requirements" },
  { value: "weekly", label: "Weekly reports" },
  { value: "dtr", label: "DTR" },
  { value: "midterm", label: "Midterm evaluation" },
  { value: "final", label: "Final evaluation" },
];

const EVALUATION_KEYS: Partial<Record<View, EvaluationKey>> = {
  midterm: "MIDTERM_EVALUATION",
  final: "FINAL_EVALUATION",
};

const COL = { requirement: 74, moa: 112, status: 132, completion: 300 };

/** Sa Pre-deployment tab, ito lang ang mapipiling status */
const PRE_STATUSES: PlacementKey[] = ["APPROVED", "DEPLOYED"];

// Kanang bahagi ng hati sa Post-deployment
const EMPLOYMENT_COL = {
  hired: 150,
  job: 140,
  level: 112,
  predicted: 112,
  confidence: 100,
  predictedAt: 140,
};
const EMPLOYMENT_WIDTH =
  EMPLOYMENT_COL.hired + EMPLOYMENT_COL.job + EMPLOYMENT_COL.level;
// Prediction (model output): nakatago sa simula, ipinapakita sa Columns o sa "Prediction" na button
const PREDICTION_WIDTH =
  EMPLOYMENT_COL.predicted +
  EMPLOYMENT_COL.confidence +
  EMPLOYMENT_COL.predictedAt;

// Ang hiwalay na column na naghahati sa kaliwa at kanan
const DIVIDER_COL = 16;
const DIVIDER_CELL = "border-x border-x-foreground/25 bg-foreground/10 p-0";

const GROUP_LABEL =
  "h-8 px-2 text-[11px] font-semibold uppercase tracking-wide text-muted-foreground";

const STATUS_CONFIG: Record<
  TrackingStatus,
  {
    label: string;
    short: string;
    Icon: typeof CircleCheck;
    iconClass: string;
    chipClass: string;
  }
> = {
  ASSIGNED: {
    label: "Assigned",
    short: "Assigned",
    Icon: CircleDashed,
    iconClass: "text-muted-foreground/60",
    chipClass: "border-dashed text-muted-foreground hover:bg-muted",
  },
  FOR_CHECKING: {
    label: "For checking",
    short: "Checking",
    Icon: Clock,
    iconClass: "text-amber-500",
    chipClass:
      "border-amber-500/40 bg-amber-500/10 text-amber-700 dark:text-amber-400",
  },
  CHECKED: {
    label: "Checked",
    short: "Checked",
    Icon: CircleCheck,
    iconClass: "text-emerald-600 dark:text-emerald-400",
    chipClass:
      "border-emerald-600/30 bg-emerald-600/10 text-emerald-700 dark:text-emerald-400",
  },
  INVALID: {
    label: "Invalid",
    short: "Invalid",
    Icon: CircleX,
    iconClass: "text-destructive",
    chipClass: "border-destructive/30 bg-destructive/10 text-destructive",
  },
};

const JOB_CONFIG: Record<JobRelated, { label: string; chipClass: string }> = {
  RELATED: {
    label: "Related",
    chipClass:
      "border-emerald-600/30 bg-emerald-600/10 text-emerald-700 dark:text-emerald-400",
  },
  SOMEWHAT_RELATED: {
    label: "Somewhat related",
    chipClass: "border-sky-600/30 bg-sky-600/10 text-sky-700 dark:text-sky-400",
  },
  UNRELATED: {
    label: "Unrelated",
    chipClass:
      "border-amber-500/40 bg-amber-500/10 text-amber-700 dark:text-amber-400",
  },
};

const LEVEL_CONFIG: Record<
  EmployabilityLevel,
  { label: string; chipClass: string }
> = {
  HIGH: {
    label: "High",
    chipClass:
      "border-emerald-600/30 bg-emerald-600/10 text-emerald-700 dark:text-emerald-400",
  },
  AVERAGE: {
    label: "Average",
    chipClass:
      "border-amber-500/40 bg-amber-500/10 text-amber-700 dark:text-amber-400",
  },
  LOW: {
    label: "Low",
    chipClass: "border-destructive/30 bg-destructive/10 text-destructive",
  },
};

const JOB_OPTIONS: ChoiceOption<JobRelated>[] = (
  Object.keys(JOB_CONFIG) as JobRelated[]
).map((value) => ({ value, ...JOB_CONFIG[value] }));

const LEVEL_OPTIONS: ChoiceOption<EmployabilityLevel>[] = (
  Object.keys(LEVEL_CONFIG) as EmployabilityLevel[]
).map((value) => ({ value, ...LEVEL_CONFIG[value] }));

const TYPE_LABELS: Record<RequirementType, string> = {
  initial: "initial",
  pre: "pre-deployment",
  post: "post-deployment",
};

interface EmploymentResult {
  hiredDate: string | null;
  jobRelated: JobRelated | null;
  employabilityLevel: EmployabilityLevel | null;
}

interface FilterChipsProps<T extends string> {
  value: T;
  options: { value: T; label: string; count: number }[];
  onChange: (value: T) => void;
}

function FilterChips<T extends string>({
  value,
  options,
  onChange,
}: FilterChipsProps<T>) {
  return (
    <div className="mb-3 flex flex-wrap items-center gap-1">
      <span className="mr-1 text-xs text-muted-foreground">Show</span>
      {options.map((option) => (
        <Button
          key={option.value}
          type="button"
          size="sm"
          variant={value === option.value ? "default" : "outline"}
          onClick={() => onChange(option.value)}
        >
          {option.label} ({option.count})
        </Button>
      ))}
    </div>
  );
}

export default function Tracking() {
  // Batch 24: read-only kapag naka-archive ang semester
  const { readOnly } = useSemesterReadOnly();
  const {
    semesters,
    archivedSemesters,
    loaded: semestersLoaded,
    error: semestersError,
    semesterId,
  } = useSemesterSelection();

  // Galing sa "Open Tracking" ng Requirements page: diretso sa evaluation
  const requested = useLocation().state as { type?: RequirementType; view?: View } | null;
  // Ang URL muna (Back/Forward, refresh), saka ang galing sa Requirements page
  const [type, setType] = useState<RequirementType>(
    () => requested?.type ?? readParam<RequirementType>("tab", ["initial", "pre", "post"], "initial"),
  );
  /** Batch 12: ang ika-apat na tab (Company information); ang Initial/Pre/Post ay hindi nagbabago */
  const [companyInfoTab, setCompanyInfoTab] = useState(
    () => !requested?.type && new URLSearchParams(window.location.search).get("tab") === "company-info",
  );
  const [, setSearchParams] = useSearchParams();
  // Phone: ang aktibong tab ay laging nakikita sa tab bar na nag-i-scroll pahalang
  useEffect(() => {
    document.querySelector('[role="tablist"] [role="tab"][aria-selected="true"]')?.scrollIntoView({ block: "nearest", inline: "nearest" });
  }, [companyInfoTab]);
  const [view, setView] = useState<View>(
    () => requested?.view ?? readParam<View>("view", ["requirements", "weekly", "dtr", "midterm", "final"], "requirements"),
  );
  const [reviewTarget, setReviewTarget] = useState<{
    student: TrackingStudent;
    requirement: TrackingRequirement;
  } | null>(null);

  const [search, setSearch] = useState(() => readText("q"));
  // Mga column na itinago (ang Department at ang Prediction ay nakatago sa simula)
  // Sa Pre-deployment: ang Company ay nakatago sa simula (Status lang ang nakikita)
  const columns = useHiddenColumns(
    `tracking-${type}`,
    type === "pre"
      ? ["department", "prediction", "deployedOn", "trainingPeriod", "company"]
      : ["department", "prediction", "deployedOn", "trainingPeriod"],
  );
  const showDepartment = !columns.isHidden("department");
  const showMoa = !columns.isHidden("moa");
  const showStatusCol = !columns.isHidden("status");
  const showCompanyCol = !columns.isHidden("company");
  const [placementFilter, setPlacementFilter] = useState<PlacementFilter>(
    () => readParam<PlacementFilter>("placement", ["all", "with", "without"], "all"),
  );
  const [ojtFilter, setOjtFilter] = useState<OjtFilter>(
    () => readParam<OjtFilter>("ojt", ["all", "completed", "pending"], "all"),
  );
  /** ?need= (hal. galing sa dashboard): ang simulang Status filter (For checking o Invalid, sa kahit anong requirement) */
  const [initialNeed] = useState<NeedFilter>(() => readParam<NeedFilter>("need", ["all", "checking", "invalid"], "all"));
  const [density, setDensity] = useState<Density>(
    () => readParam<Density>("density", ["comfortable", "compact"], (localStorage.getItem("tracking-density") as Density) || "comfortable"),
  );
  /** Phone: card ang default; puwedeng buong table (para sa lahat ng column at aksyon) */
  const [phoneTable, setPhoneTable] = useState(false);
  const [page, setPage] = useState(() => readNumber("page", 1));
  /** Galing sa "Open in Tracking": naka-highlight ang student na ito sandali (Batch 11) */
  const [focusId, setFocusId] = useState<number | null>(() => readNumber("focus", 0) || null);
  /** Buod ng student (pangalan sa table) */
  const [summaryId, setSummaryId] = useState<number | null>(null);
  const [pageSize, setPageSize] = useState(() => readNumber("size", 10, [10, 20, 50]));
  const [prevSemesterId, setPrevSemesterId] = useState(semesterId);
  if (prevSemesterId !== semesterId) {
    setPrevSemesterId(semesterId);
    // Unang pagdating ng semester: panatilihin ang page galing sa URL
    if (prevSemesterId !== null) setPage(1);
  }
  const [pendingCell, setPendingCell] = useState<string | null>(null);
  const [pendingMoa, setPendingMoa] = useState<number | null>(null);
  const [pendingPlacement, setPendingPlacement] = useState<number | null>(null);
  const [placementConfirm, setPlacementConfirm] = useState<{
    student: TrackingStudent;
    status: PlacementKey;
  } | null>(null);
  const [pendingEmployment, setPendingEmployment] = useState<string | null>(
    null,
  );
  const [actionError, setActionError] = useState("");
  const [notice, setNotice] = useState("");
  const [assignTarget, setAssignTarget] = useState<TrackingStudent | null>(
    null,
  );
  const [completeTarget, setCompleteTarget] = useState<TrackingStudent | null>(
    null,
  );

  const [addRequirementOpen, setAddRequirementOpen] = useState(false);
  const [addWeekOpen, setAddWeekOpen] = useState(false);
  const [addMonthOpen, setAddMonthOpen] = useState(false);

  const showPlacement = PLACEMENT_TYPES.includes(type);
  // Pre-deployment tab: may Status (Approved o Deployed lang) at Company, parehong naitatago
  const isPre = type === "pre";
  const showPreStatus = isPre && showStatusCol;
  const showPreCompany = isPre && showCompanyCol;
  const showPreDepartment = isPre && showDepartment;
  const showCompletion = COMPLETION_TYPES.includes(type);
  // Petsa ng pag-deploy at period of training: opsyonal na column (nakatago sa simula) sa Pre at Post
  const showDeployedOn = (showPlacement || showCompletion) && !columns.isHidden("deployedOn");
  const showTrainingPeriod = (showPlacement || showCompletion) && !columns.isHidden("trainingPeriod");
  const dateCols = (showDeployedOn ? 1 : 0) + (showTrainingPeriod ? 1 : 0);
  const dateColsWidth = (showDeployedOn ? 170 : 0) + (showTrainingPeriod ? 190 : 0);
  /** Itatanong ang petsa at oras ng pag-deploy; afterAssign = kaka-assign lang ng company (Skip kapag isinara) */
  const [deployAsk, setDeployAsk] = useState<{ student: TrackingStudent; afterAssign: boolean } | null>(null);
  const [deployEdit, setDeployEdit] = useState<TrackingStudent | null>(null);
  const [periodEdit, setPeriodEdit] = useState<TrackingStudent | null>(null);
  /** Pinindot ang Confirm o Skip (hindi lang isinara ang dialog). Ref: binabasa ng lumang closure ng dialog */
  const deployAskDone = useRef(false);
  const hasSubViews = type === REPORTS_TAB;
  const activeView: View = hasSubViews ? view : "requirements";
  const evaluationKey = EVALUATION_KEYS[activeView];

  const { data, error, loading, reload, refresh, update } =
    useSectionData<TrackingData>("/coordinator/tracking", semesterId, { type });
  // Ang mga filter (Status, Company, Course, Subject code, Sex at birth): para sa lahat ng view ng Tracking;
  // bumabalik sa "All" kapag nagpalit ng semester, tab o view
  const trackingFilters = useTrackingFilters(
    data?.students,
    semesterId === null ? null : `${semesterId}|${type}|${activeView}`,
    initialNeed === "all" ? NO_TRACKING_FILTERS : { ...NO_TRACKING_FILTERS, status: initialNeed === "checking" ? "FOR_CHECKING" : "INVALID" },
  );
  const filterValue = trackingFilters.filters;
  /** Ang chip na "For checking"/"Invalid" ay ang Status filter sa kahit anong requirement */
  const needFilter: NeedFilter = filterValue.scope === ""
    ? filterValue.status === "FOR_CHECKING" ? "checking" : filterValue.status === "INVALID" ? "invalid" : "all"
    : "all";
  function toggleNeed(status: "FOR_CHECKING" | "INVALID") {
    const on = filterValue.status === status && filterValue.scope === "";
    trackingFilters.setFilters({ ...filterValue, status: on ? "" : status, scope: "" });
    setPage(1);
  }
  function changeFilters(next: TrackingFilterValue) {
    trackingFilters.setFilters(next);
    setPage(1);
  }
  // Company ng bawat student (ayon sa ID), para rin sa Weekly, DTR at evaluation (iisang listahan ng student)
  const companyById = useMemo(
    () => new Map((data?.students ?? []).map((s) => [s.id, s.companyName] as const)),
    [data],
  );
  const companyOf = useCallback(
    (id: number) => (companyById.has(id) ? companyById.get(id)! : undefined),
    [companyById],
  );

  useUrlState(
    { tab: companyInfoTab ? "company-info" : type, view, q: search.trim(), placement: placementFilter, ojt: ojtFilter, need: needFilter, density, page, size: pageSize, focus: focusId },
    { tab: "initial", view: "requirements", placement: "all", ojt: "all", need: "all", density: "comfortable", page: 1, size: 10 },
  );

  // "Open in Tracking": ipakita ang row ng student, saka alisin ang highlight pagkalipas ng ilang segundo
  const focusReady = focusId !== null && (data?.students ?? []).some((x) => x.id === focusId);
  useEffect(() => {
    if (!focusReady || focusId === null) return;
    document.getElementById(`tracking-row-${focusId}`)?.scrollIntoView({ block: "center", behavior: "smooth" });
    const timer = setTimeout(() => setFocusId(null), 3500);
    return () => clearTimeout(timer);
  }, [focusReady, focusId]);

  useEffect(() => {
    if (!notice) return;
    const timer = setTimeout(() => setNotice(""), 4000);
    return () => clearTimeout(timer);
  }, [notice]);

  const semesterName =
    // Batch 24: kasama ang naka-archive na semester (napipili pa rin, read-only)
    [...semesters, ...archivedSemesters].find((s) => s.id === semesterId)?.semester ?? "";

  const allStudents = data?.students ?? [];
  // Status ng requirement: "Any" = lahat ng requirement ng tab; ang N/A ay hindi tumutugma
  const requirementIds = useMemo(() => (data?.requirements ?? []).map((r) => String(r.id)), [data]);
  const statusSourceOf = useCallback(
    (s: TrackingStudent): StatusSource => ({
      ids: requirementIds,
      statusOf: (id) => ((s.notRequired ?? []).includes(Number(id)) ? null : (s.statuses[id] ?? "ASSIGNED")),
    }),
    [requirementIds],
  );
  const matchesBar = useCallback(
    (s: TrackingStudent, f: TrackingFilterValue) =>
      matchesTrackingFilters(s, f, { companyOf, status: statusSourceOf(s) }),
    [companyOf, statusSourceOf],
  );
  // Ang mga bilang ng chip ay sumusunod sa mga filter (maliban sa sarili nitong filter); walang filter = lahat
  const statusBase = trackingFilters.active
    ? allStudents.filter((s) => matchesBar(s, { ...filterValue, status: "", scope: "" }))
    : allStudents;
  const companyBase = trackingFilters.active
    ? allStudents.filter((s) => matchesBar(s, { ...filterValue, company: "" }))
    : allStudents;
  const ojtBase = trackingFilters.active ? allStudents.filter((s) => matchesBar(s, filterValue)) : allStudents;
  const placementCounts = {
    all: companyBase.length,
    with: companyBase.filter((s) => s.companyName !== null).length,
    without: companyBase.filter((s) => s.companyName === null).length,
  };
  const ojtCounts = {
    all: ojtBase.length,
    completed: ojtBase.filter((s) => s.status === "Completed").length,
    pending: ojtBase.filter((s) => s.status !== "Completed").length,
  };

  const filtered = useMemo(() => {
    let rows = (data?.students ?? []).filter((s) => matchesBar(s, filterValue));

    if (showPlacement && placementFilter !== "all") {
      rows = rows.filter((s) =>
        placementFilter === "with"
          ? s.companyName !== null
          : s.companyName === null,
      );
    }

    if (showCompletion && ojtFilter !== "all") {
      rows = rows.filter((s) =>
        ojtFilter === "completed"
          ? s.status === "Completed"
          : s.status !== "Completed",
      );
    }

    const q = search.trim().toLowerCase();
    if (!q) return rows;
    return rows.filter((s) =>
      `${s.lastname} ${s.firstname} ${s.studentNumber} ${showPlacement ? (s.companyName ?? "") : ""}`
        .toLowerCase()
        .includes(q),
    );
  }, [data, search, showPlacement, showCompletion, placementFilter, ojtFilter, filterValue, matchesBar]);

  /** May filter o search (para sa "No students match these filters") */
  const anyFilter = search.trim() !== "" || placementFilter !== "all" || ojtFilter !== "all" || trackingFilters.active;
  /** May search o chip (hindi kasama ang mga filter sa bar) */
  const extraActive = search.trim() !== ""
    || (activeView === "requirements" && ((showPlacement && placementFilter !== "all") || (showCompletion && ojtFilter !== "all")));
  function clearFilters() {
    setSearch("");
    setPlacementFilter("all");
    setOjtFilter("all");
    trackingFilters.clear();
    setPage(1);
  }
  /** Ang filter bar ng isang view (pare-pareho sa lahat; ang saklaw ng Status ay galing sa view) */
  function filterBar(scope: StatusScope | null, shown: number, total: number) {
    return (
      <TrackingFilterBar
        value={filterValue}
        options={trackingFilters.options}
        onChange={changeFilters}
        onClear={clearFilters}
        scope={scope}
        shown={shown}
        total={total}
        extraActive={extraActive}
      />
    );
  }

  const totalPages = Math.max(1, Math.ceil(filtered.length / pageSize));
  const currentPage = Math.min(page, totalPages);
  const pageRows = filtered.slice(
    (currentPage - 1) * pageSize,
    currentPage * pageSize,
  );
  const offset = (currentPage - 1) * pageSize;

  const selection = useRowSelection(
    filtered.map((s) => s.id),
    pageRows.map((s) => s.id),
    String(semesterId),
    trackingFilterKey(filterValue),
  );

  const visibleRequirements = (data?.requirements ?? []).filter(
    (r) => !columns.isHidden(`req:${r.id}`),
  );
  const requirementCount = visibleRequirements.length;
  // Iisang "Advanced settings": ang mga column na naitatago, saka ang mga requirement (Batch 11)
  const columnOptions = [
    ...(showPlacement
      ? [
          { key: "moa", label: "MOA", group: "Columns" },
          { key: "status", label: "Status", group: "Columns" },
          { key: "company", label: "Company", group: "Columns" },
          { key: "department", label: "Department", group: "Columns" },
        ]
      : []),
    ...(isPre
      ? [
          { key: "status", label: "Status", group: "Columns" },
          { key: "company", label: "Company", group: "Columns" },
          { key: "department", label: "Department", group: "Columns" },
        ]
      : []),
    ...(showPlacement || showCompletion
      ? [
          { key: "deployedOn", label: "Deployed on", group: "Columns" },
          { key: "trainingPeriod", label: "Period of training", group: "Columns" },
        ]
      : []),
    ...(showCompletion
      ? [{ key: "prediction", label: "Prediction (model output)", group: "Columns" }]
      : []),
    ...(data?.requirements ?? []).map((r) => ({
      key: `req:${r.id}`,
      label: r.title,
      group: "Requirements",
    })),
  ];
  const showPrediction = showCompletion && !columns.isHidden("prediction");
  const tableMinWidth =
    STUDENT_COLS_WIDTH +
    SELECT_COL +
    requirementCount * COL.requirement +
    (showPlacement
      ? (showMoa ? COL.moa : 0) +
        (showStatusCol ? COL.status : 0) +
        (showCompanyCol ? 180 : 0) +
        (showDepartment ? 160 : 0) +
        dateColsWidth
      : showCompletion
        ? COL.completion +
          dateColsWidth +
          DIVIDER_COL +
          EMPLOYMENT_WIDTH +
          (showPrediction ? PREDICTION_WIDTH : 0) +
          24
        : 120 + (showPreStatus ? COL.status : 0) + (showPreCompany ? 180 : 0) + (showPreDepartment ? 160 : 0));
  const emptyColSpan =
    5 +
    requirementCount +
    (showPlacement
      ? (showMoa ? 1 : 0) +
        (showStatusCol ? 1 : 0) +
        (showCompanyCol ? 1 : 0) +
        (showDepartment ? 1 : 0) +
        dateCols
      : showCompletion
        ? 6 + dateCols + (showPrediction ? 3 : 0)
        : 1 + (showPreStatus ? 1 : 0) + (showPreCompany ? 1 : 0) + (showPreDepartment ? 1 : 0));

  const addLabel =
    activeView === "weekly"
      ? "Add week"
      : activeView === "dtr"
        ? "Add month"
        : "Add requirement";

  function openAdd() {
    if (activeView === "weekly") setAddWeekOpen(true);
    else if (activeView === "dtr") setAddMonthOpen(true);
    else setAddRequirementOpen(true);
  }

  function updateStudent(studentId: number, patch: Partial<TrackingStudent>) {
    update((d) => ({
      ...d,
      students: d.students.map((s) =>
        s.id === studentId ? { ...s, ...patch } : s,
      ),
    }));
  }

  function applyStatus(
    studentId: number,
    requirementId: number,
    status: TrackingStatus,
  ) {
    update((d) => ({
      ...d,
      students: d.students.map((s) =>
        s.id === studentId
          ? {
              ...s,
              statuses: { ...s.statuses, [String(requirementId)]: status },
            }
          : s,
      ),
    }));
  }

  async function changeStatus(
    student: TrackingStudent,
    requirement: TrackingRequirement,
    status: TrackingStatus,
  ) {
    setPendingCell(`${student.id}-${requirement.id}`);
    setActionError("");

    try {
      await api.patch("/coordinator/tracking/status", {
        studentId: student.id,
        requirementId: requirement.id,
        status,
      });
      applyStatus(student.id, requirement.id, status);
    } catch (err) {
      setActionError(getErrorMessage(err, "Failed to update the status."));
    } finally {
      setPendingCell(null);
    }
  }

  /** I-deploy kasama ang petsa at oras (null = ngayon) */
  async function deployNow(student: TrackingStudent, deployedAt: string | null) {
    await changePlacement(student, "DEPLOYED", false, deployedAt);
  }

  async function changePlacement(
    student: TrackingStudent,
    status: PlacementKey,
    removePlacement = false,
    /** Galing sa DeployDialog: ang pinili, o null (Skip = ngayon) */
    deployedAt?: string | null,
    /** "pre" = galing sa Pre-deployment tab (Approved at Deployed lang; sinusuri din ng server) */
    context?: "pre",
  ) {
    // Ang Deployed ay nangangailangan ng company: buksan ang pag-assign
    if (status === "DEPLOYED" && student.companyName === null) {
      setAssignTarget(student);
      setNotice(
        `Assign a company to ${formatStudentName(student)} to mark them as Deployed.`,
      );
      return;
    }

    // Bagong pag-deploy: itanong muna ang petsa at oras (opsyonal)
    if (status === "DEPLOYED" && deployedAt === undefined) {
      setDeployAsk({ student, afterAssign: false });
      return;
    }

    // Ang pag-alis sa Deployed ay nag-aalis din ng company: magtanong muna
    if (status !== "DEPLOYED" && student.companyName !== null && !removePlacement) {
      setPlacementConfirm({ student, status });
      return;
    }

    setPendingPlacement(student.id);
    setActionError("");
    try {
      const res = await api.patch<{ status: string; placementRemoved: boolean }>(
        "/coordinator/placement/status",
        { studentId: student.id, status, removePlacement, deployedAt: deployedAt ?? null, context: context ?? null },
      );
      updateStudent(student.id, {
        status: res.data.status,
        ...(res.data.placementRemoved
          ? { companyName: null, departmentName: null }
          : {}),
      });
      setNotice(
        `${formatStudentName(student)} is now ${res.data.status}${
          res.data.placementRemoved ? " and was removed from the company" : ""
        }.`,
      );
      // Isabay sa server para tama ang Company at Department
      await refresh();
    } catch (err) {
      setActionError(getErrorMessage(err, "Failed to update the status."));
      await refresh();
    } finally {
      setPendingPlacement(null);
    }
  }

  async function changeMoa(student: TrackingStudent, value: MoaValue) {
    setPendingMoa(student.id);
    setActionError("");

    try {
      const res = await api.patch<{ moaStatus: string }>(
        `/coordinator/students/${student.id}/moa`,
        { status: value },
      );
      updateStudent(student.id, { moaStatus: res.data.moaStatus });
    } catch (err) {
      setActionError(getErrorMessage(err, "Failed to update the MOA status."));
    } finally {
      setPendingMoa(null);
    }
  }

  async function saveEmployment(
    student: TrackingStudent,
    field: EmploymentField,
    value: string | null,
  ) {
    const name = formatStudentName(student);
    setPendingEmployment(`${student.id}-${field}`);

    try {
      const res = await api.patch<EmploymentResult>(
        `/coordinator/students/${student.id}/employment`,
        { [field]: value },
      );
      updateStudent(student.id, {
        hiredDate: res.data.hiredDate,
        jobRelated: res.data.jobRelated,
        employabilityLevel: res.data.employabilityLevel,
      });

      if (field === "hiredDate") {
        notify.success(
          res.data.hiredDate
            ? `Hired date of ${name} set to ${formatLongDate(res.data.hiredDate)}.`
            : `Hired date of ${name} cleared.`,
        );
      } else if (field === "jobRelated") {
        notify.success(
          res.data.jobRelated
            ? `Job of ${name} marked as ${JOB_CONFIG[res.data.jobRelated].label.toLowerCase()} to the course.`
            : `Job relation of ${name} cleared.`,
        );
      } else {
        notify.success(
          res.data.employabilityLevel
            ? `Employability of ${name} set to ${LEVEL_CONFIG[res.data.employabilityLevel].label}.`
            : `Employability of ${name} cleared.`,
        );
      }
    } catch (err) {
      notify.error(getErrorMessage(err, "Failed to save the change."));
    } finally {
      setPendingEmployment(null);
    }
  }

  function handleRequirementAdded(requirement: TrackingRequirement) {
    setNotice(
      `"${requirement.title}" was added to ${TYPE_LABELS[type]} requirements.`,
    );

    if (!data) {
      reload();
      return;
    }

    update((d) => ({
      ...d,
      requirements: [...d.requirements, requirement],
      students: d.students.map((s) => ({
        ...s,
        statuses: {
          ...s.statuses,
          [String(requirement.id)]: "ASSIGNED" as TrackingStatus,
        },
      })),
    }));
  }

  const noSemester = semestersLoaded && semesterId === null && !semestersError;

  return (
    <DashboardLayout wide>
      <PageHeader
        title="Tracking"
        description="Monitor student requirements, weekly reports, daily time records, MOA, and company placement."
      />

      {/* Magkatabi lang ang tabs at ang toolbar sa napakalapad na screen (may dalawang filter na ang toolbar) */}
      <div className="mb-3 flex flex-col gap-3 2xl:flex-row 2xl:items-center 2xl:justify-between">
        <Tabs
          value={companyInfoTab ? "company-info" : type}
          onValueChange={(value) => {
            if (value === "company-info") {
              setCompanyInfoTab(true);
              return;
            }
            if (companyInfoTab) {
              setCompanyInfoTab(false);
              // Ang filter ng Company information (ci_*) ay para lang sa tab na iyon
              setSearchParams((prev) => {
                const p = new URLSearchParams(prev);
                for (const k of [...p.keys()]) if (k.startsWith("ci_")) p.delete(k);
                return p;
              }, { replace: true });
            }
            setType(value as RequirementType);
            setPage(1);
          }}
          className="min-w-0 max-w-full"
        >
          <TabsList className="max-w-full justify-start overflow-x-auto overscroll-x-contain">
            <TabsTrigger value="initial">Initial</TabsTrigger>
            <TabsTrigger value="pre">Pre-deployment</TabsTrigger>
            <TabsTrigger value="post">Post-deployment</TabsTrigger>
            <TabsTrigger value="company-info">Company information</TabsTrigger>
          </TabsList>
        </Tabs>

        <div className={cn("flex flex-wrap items-center gap-2", companyInfoTab && "hidden")}>
          <div className="relative w-full sm:w-56">
            <Search className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" />
            <Input
              placeholder={
                activeView === "requirements" && showPlacement
                  ? "Search student or company..."
                  : "Search student..."
              }
              className="pl-9"
              value={search}
              onChange={(e) => {
                setSearch(e.target.value);
                setPage(1);
              }}
            />
          </div>

          {activeView === "requirements" && (
            <>
            <Button
              type="button"
              variant="outline"
              size="sm"
              aria-pressed={density === "compact"}
              title={density === "compact" ? "Show roomier rows" : "Show more rows on screen"}
              className="max-md:hidden"
              onClick={() => {
                const next = density === "compact" ? "comfortable" : "compact";
                setDensity(next);
                localStorage.setItem("tracking-density", next);
              }}
            >
              <Rows3 className="h-4 w-4" />
              {density === "compact" ? "Compact" : "Comfortable"}
            </Button>
            <ColumnsMenu
              options={columnOptions}
              hidden={columns.hidden}
              onToggle={columns.toggle}
              onShowAll={columns.showAll}
              onHideAll={() => columns.setHidden(columnOptions.map((o) => o.key))}
              label="Advanced settings"
            />
            </>
          )}

          {!evaluationKey && (
            <Button
              type="button"
              disabled={
                semesterId === null || (activeView === "requirements" && loading)
              }
              onClick={openAdd}
            >
              <Plus className="h-4 w-4" />
              {addLabel}
            </Button>
          )}
        </div>
      </div>

      {/* Batch 12: Company information (iisang component kasama ng Students) sa sariling tab */}
      {companyInfoTab && semesterId !== null && (
        <CompanyInformationTable key={semesterId} semesterId={semesterId} placement="tracking" onChanged={refresh} />
      )}

      <div className={companyInfoTab ? "hidden" : undefined}>
      {hasSubViews && (
        <nav
          className="mb-4 flex gap-1 overflow-x-auto overscroll-x-contain border-b"
          aria-label="Pre-deployment sections"
        >
          {VIEWS.map((v) => (
            <button
              key={v.value}
              type="button"
              onClick={() => {
                setView(v.value);
                setPage(1);
              }}
              className={cn(
                "-mb-px shrink-0 whitespace-nowrap border-b-2 px-3 py-2 text-sm font-medium outline-none pointer-coarse:py-3 transition-colors focus-visible:ring-2 focus-visible:ring-ring",
                activeView === v.value
                  ? "border-primary text-foreground"
                  : "border-transparent text-muted-foreground hover:text-foreground",
              )}
            >
              {v.label}
            </button>
          ))}
        </nav>
      )}

      {semestersError && (
        <Alert variant="destructive" className="mb-3">
          <AlertDescription>{semestersError}</AlertDescription>
        </Alert>
      )}

      {!evaluationKey && (
        <RequirementsBulkActions
          selection={selection}
          filteredTotal={filtered.length}
          requirements={data?.requirements ?? []}
          showPlacement={showPlacement}
          showCompletion={showCompletion}
          onDone={refresh}
        />
      )}

      {noSemester && (
        <div className="isolate rounded-xl border bg-card">
          <p className="py-16 text-center text-sm text-muted-foreground">
            No active semester found. Ask the director to add one.
          </p>
        </div>
      )}

      {semesterId !== null && activeView === "weekly" && (
        <WeeklyPanel
          semesterId={semesterId}
          semesterName={semesterName}
          search={search}
          filters={filterValue}
          companyOf={companyOf}
          filterBar={filterBar}
          onClearFilters={clearFilters}
          addOpen={addWeekOpen}
          onAddOpenChange={setAddWeekOpen}
        />
      )}

      {semesterId !== null && activeView === "dtr" && (
        <DtrPanel
          semesterId={semesterId}
          semesterName={semesterName}
          search={search}
          filters={filterValue}
          companyOf={companyOf}
          filterBar={filterBar}
          onClearFilters={clearFilters}
          addOpen={addMonthOpen}
          onAddOpenChange={setAddMonthOpen}
        />
      )}

      {semesterId !== null && evaluationKey && (
        <EvaluationPanel
          key={evaluationKey}
          semesterId={semesterId}
          evaluationKey={evaluationKey}
          search={search}
          filters={filterValue}
          companyOf={companyOf}
          filterBar={filterBar}
          onClearFilters={clearFilters}
        />
      )}

      {semesterId !== null && activeView === "requirements" && (
        <>
          {data && (data.requirements.length > 0 || showCompletion) && filterBar(
            {
              label: "Requirement",
              anyLabel: "Any requirement",
              options: data.requirements.map((r) => ({ value: String(r.id), label: r.title })),
            },
            filtered.length,
            data.students.length,
          )}

          {data && (data.requirements.length > 0 || showCompletion) && (
            <SummaryStrip
              items={[
                {
                  key: "checking",
                  label: "For checking",
                  count: statusBase.filter((s) => hasStatus(s, "FOR_CHECKING")).length,
                  active: needFilter === "checking",
                  tone: "border-amber-500/40 bg-amber-500/10 text-amber-800 dark:text-amber-300",
                  onClick: () => toggleNeed("FOR_CHECKING"),
                },
                {
                  key: "invalid",
                  label: "Invalid",
                  count: statusBase.filter((s) => hasStatus(s, "INVALID")).length,
                  active: needFilter === "invalid",
                  tone: "border-red-500/40 bg-red-500/10 text-red-700 dark:text-red-300",
                  onClick: () => toggleNeed("INVALID"),
                },
                ...(showPlacement
                  ? [{
                      key: "nocompany",
                      label: "No company",
                      count: placementCounts.without,
                      active: placementFilter === "without",
                      tone: "border-sky-500/40 bg-sky-500/10 text-sky-800 dark:text-sky-300",
                      onClick: () => { setPlacementFilter(placementFilter === "without" ? "all" : "without"); setPage(1); },
                    }]
                  : []),
                ...(showCompletion
                  ? [{
                      key: "completed",
                      label: "Completed",
                      count: ojtCounts.completed,
                      active: ojtFilter === "completed",
                      tone: "border-emerald-600/40 bg-emerald-600/10 text-emerald-800 dark:text-emerald-300",
                      onClick: () => { setOjtFilter(ojtFilter === "completed" ? "all" : "completed"); setPage(1); },
                    }]
                  : []),
              ]}
            />
          )}

          {data &&
            (data.requirements.length > 0 || showCompletion) &&
            showPlacement && (
              <FilterChips<PlacementFilter>
                value={placementFilter}
                options={[
                  { value: "all", label: "All", count: placementCounts.all },
                  {
                    value: "with",
                    label: "With company",
                    count: placementCounts.with,
                  },
                  {
                    value: "without",
                    label: "No company",
                    count: placementCounts.without,
                  },
                ]}
                onChange={(value) => {
                  setPlacementFilter(value);
                  setPage(1);
                }}
              />
            )}

          {data && showCompletion && (
            <FilterChips<OjtFilter>
              value={ojtFilter}
              options={[
                { value: "all", label: "All", count: ojtCounts.all },
                {
                  value: "completed",
                  label: "Completed",
                  count: ojtCounts.completed,
                },
                {
                  value: "pending",
                  label: "Not completed",
                  count: ojtCounts.pending,
                },
              ]}
              onChange={(value) => {
                setOjtFilter(value);
                setPage(1);
              }}
            />
          )}

          <div className="mb-3 flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-muted-foreground">
            {(Object.keys(STATUS_CONFIG) as TrackingStatus[]).map((status) => {
              const { chipClass, label } = STATUS_CONFIG[status];
              return (
                <span
                  key={status}
                  className={cn(
                    "inline-flex h-5 items-center rounded-md border px-1.5 text-[11px] font-medium",
                    chipClass,
                  )}
                >
                  {label}
                </span>
              );
            })}
            {data?.requirements.some((r) => audienceBadge(r.appliesTo)) && (
              <span
                title={NOT_REQUIRED_CONFIG.title}
                className={cn(
                  "inline-flex h-5 items-center rounded-md border px-1.5 text-[11px] font-medium",
                  NOT_REQUIRED_CONFIG.chipClass,
                )}
              >
                N/A = not required for this student
              </span>
            )}
            <span className="text-muted-foreground/70">
              · Use the dropdown in each cell to change a status. Choose
              Assigned to reset it.
            </span>
            {data && (
              <span className="ml-auto">
                {filtered.length} of {data.students.length} students ·{" "}
                {data.requirements.length} requirements
              </span>
            )}
          </div>

          {notice && (
            <Alert className="mb-3">
              <AlertDescription>{notice}</AlertDescription>
            </Alert>
          )}

          {actionError && (
            <Alert variant="destructive" className="mb-3">
              <AlertDescription>{actionError}</AlertDescription>
            </Alert>
          )}

          {error && (
            <Alert variant="destructive" className="mb-3">
              <AlertDescription className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
                {error}
                <Button variant="outline" size="sm" onClick={reload}>
                  Retry
                </Button>
              </AlertDescription>
            </Alert>
          )}

          <div className="isolate rounded-xl border bg-card">
            {loading && (
              <div className="flex flex-col gap-2 p-4">
                {Array.from({ length: 8 }).map((_, i) => (
                  <Skeleton key={i} className="h-8 w-full" />
                ))}
              </div>
            )}

            {data && data.requirements.length === 0 && !showCompletion && (
              <div className="flex flex-col items-center gap-3 py-16">
                <p className="text-sm text-muted-foreground">
                  No {TYPE_LABELS[type]} requirements have been created for this
                  semester yet.
                </p>
                <Button
                  type="button"
                  disabled={readOnly}
                  title={readOnly ? ARCHIVED_TOOLTIP : undefined}
                  onClick={() => setAddRequirementOpen(true)}
                >
                  <Plus className="h-4 w-4" />
                  Add requirement
                </Button>
              </div>
            )}

            {data && (data.requirements.length > 0 || showCompletion) && (
              <>
                {/* Phone: cards (o buong table kung pinili) */}
                <div className="flex items-center justify-between gap-2 border-b px-3 py-2 md:hidden">
                  <span className="text-xs text-muted-foreground">{phoneTable ? "Table view" : "Card view"}</span>
                  <Button type="button" variant="outline" size="sm" onClick={() => setPhoneTable((v) => !v)}>
                    {phoneTable ? "Show cards" : "Show full table"}
                  </Button>
                </div>
                {!phoneTable && (
                  <div className="md:hidden">
                    <TrackingCards
                      students={pageRows}
                      requirements={visibleRequirements}
                      offset={offset}
                      onReview={(student, requirement) => setReviewTarget({ student, requirement })}
                      empty={anyFilter && allStudents.length > 0 ? <NoStudentsMatch onClear={clearFilters} /> : undefined}
                    />
                  </div>
                )}
                <ScrollShadow className={cn(!phoneTable && "max-md:hidden")}>
                <Table
                  className={cn(
                    "table-fixed text-xs",
                    // Guhit-guhit na hilera at mas malinaw na hover
                    "[&_tbody_tr:nth-child(even)]:bg-muted/25 [&_tbody_tr:hover]:bg-muted/50",
                    density === "comfortable" && "[&_tbody_td]:py-1.5",
                  )}
                  style={{ minWidth: tableMinWidth }}
                >
                  <colgroup>
                    <StudentColGroup selectable />
                    {visibleRequirements.map((r) => (
                      <col key={r.id} style={{ width: COL.requirement }} />
                    ))}
                    {showPlacement ? (
                      <>
                        {showMoa && <col style={{ width: COL.moa }} />}
                        {showStatusCol && <col style={{ width: COL.status }} />}
                        {showCompanyCol && <col />}
                        {showDepartment && <col />}
                        {showDeployedOn && <col style={{ width: 170 }} />}
                        {showTrainingPeriod && <col style={{ width: 190 }} />}
                      </>
                    ) : showCompletion ? (
                      <>
                        <col style={{ width: COL.completion }} />
                        {showDeployedOn && <col style={{ width: 170 }} />}
                        {showTrainingPeriod && <col style={{ width: 190 }} />}
                        <col style={{ width: DIVIDER_COL }} />
                        <col style={{ width: EMPLOYMENT_COL.hired }} />
                        <col style={{ width: EMPLOYMENT_COL.job }} />
                        <col style={{ width: EMPLOYMENT_COL.level }} />
                        {showPrediction && (
                          <>
                            <col style={{ width: EMPLOYMENT_COL.predicted }} />
                            <col style={{ width: EMPLOYMENT_COL.confidence }} />
                            <col style={{ width: EMPLOYMENT_COL.predictedAt }} />
                          </>
                        )}
                        <col />
                      </>
                    ) : (
                      <>
                        {showPreStatus && <col style={{ width: COL.status }} />}
                        {showPreCompany && <col style={{ width: 180 }} />}
                        {showPreDepartment && <col style={{ width: 160 }} />}
                        <col /> {/* sasalo sa natitirang lapad */}
                      </>
                    )}
                  </colgroup>

                  <TableHeader>
                    {showCompletion && (
                      <TableRow className="hover:bg-transparent">
                        <TableHead
                          colSpan={5 + requirementCount + 1 + dateCols}
                          className={GROUP_LABEL}
                        >
                          Requirements &amp; OJT
                        </TableHead>
                        <TableHead className={cn("h-8", DIVIDER_CELL)} />
                        <TableHead colSpan={3} className={GROUP_LABEL}>
                          Employment
                        </TableHead>
                        {showPrediction ? (
                          <TableHead colSpan={4} className={GROUP_LABEL}>
                            Prediction (model output)
                          </TableHead>
                        ) : (
                          <TableHead className="h-8 p-0" />
                        )}
                      </TableRow>
                    )}

                    <TableRow>
                      <StudentHeadCells
                        className="h-16"
                        selection={{
                          checked: selection.pageChecked,
                          indeterminate: selection.pageIndeterminate,
                          onChange: selection.togglePage,
                        }}
                      />

                      {visibleRequirements.map((r) => (
                        <TableHead
                          key={r.id}
                          className="h-16 whitespace-normal px-1 pb-2 text-center align-bottom"
                        >
                          <HeaderLink
                            to={`/coordinator/document-requirements/${r.id}/submissions`}
                            title={
                              r.dueDate
                                ? `${r.title} · due ${new Date(
                                    r.dueDate,
                                  ).toLocaleDateString("en-PH", {
                                    month: "short",
                                    day: "numeric",
                                    year: "numeric",
                                  })} · open the students' submissions`
                                : `${r.title} · open the students' submissions`
                            }
                          >
                            <span className="block text-[11px] font-medium leading-tight">
                              {r.title}
                            </span>
                            {audienceBadge(r.appliesTo) && (
                              <span className="mt-0.5 block text-[10px] font-normal text-muted-foreground">
                                {audienceBadge(r.appliesTo)}
                              </span>
                            )}
                          </HeaderLink>
                        </TableHead>
                      ))}

                      {showPlacement ? (
                        <>
                          {showMoa && (
                            <TableHead className="h-16 px-2 pb-2 align-bottom">
                              MOA
                            </TableHead>
                          )}
                          {showStatusCol && (
                            <TableHead className="h-16 px-2 pb-2 align-bottom">
                              Status
                            </TableHead>
                          )}
                          {showCompanyCol && (
                            <TableHead className="h-16 px-2 pb-2 align-bottom">
                              Company
                            </TableHead>
                          )}
                          {showDepartment && (
                            <TableHead className="h-16 px-2 pb-2 align-bottom">
                              Department
                            </TableHead>
                          )}
                          {showDeployedOn && (
                            <TableHead className="h-16 px-2 pb-2 align-bottom">
                              Deployed on
                            </TableHead>
                          )}
                          {showTrainingPeriod && (
                            <TableHead className="h-16 whitespace-normal px-2 pb-2 align-bottom leading-tight">
                              Period of training
                            </TableHead>
                          )}
                        </>
                      ) : showCompletion ? (
                        <>
                          <TableHead className="h-16 px-2 pb-2 align-bottom">
                            OJT status
                          </TableHead>
                          {showDeployedOn && (
                            <TableHead className="h-16 px-2 pb-2 align-bottom">
                              Deployed on
                            </TableHead>
                          )}
                          {showTrainingPeriod && (
                            <TableHead className="h-16 whitespace-normal px-2 pb-2 align-bottom leading-tight">
                              Period of training
                            </TableHead>
                          )}
                          <TableHead className={cn("h-16", DIVIDER_CELL)} />
                          <TableHead className="h-16 px-2 pb-2 align-bottom">
                            Hired date
                          </TableHead>
                          <TableHead className="h-16 whitespace-normal px-2 pb-2 align-bottom leading-tight">
                            Job related to course
                          </TableHead>
                          <TableHead className="h-16 px-2 pb-2 align-bottom">
                            Employability
                          </TableHead>
                          {showPrediction && (
                            <>
                              <TableHead className="h-16 whitespace-normal px-2 pb-2 align-bottom leading-tight">
                                Predicted level
                              </TableHead>
                              <TableHead className="h-16 whitespace-normal px-2 pb-2 align-bottom leading-tight">
                                Prediction confidence
                              </TableHead>
                              <TableHead className="h-16 px-2 pb-2 align-bottom">
                                Predicted at
                              </TableHead>
                            </>
                          )}
                          <TableHead className="h-16 p-0" />
                        </>
                      ) : (
                        <>
                          {showPreStatus && (
                            <TableHead className="h-16 px-2 pb-2 align-bottom">Status</TableHead>
                          )}
                          {showPreCompany && (
                            <TableHead className="h-16 px-2 pb-2 align-bottom">Company</TableHead>
                          )}
                          {showPreDepartment && (
                            <TableHead className="h-16 px-2 pb-2 align-bottom">Department</TableHead>
                          )}
                          <TableHead className="h-16 p-0" />
                        </>
                      )}
                    </TableRow>
                  </TableHeader>

                  <TableBody>
                    {pageRows.length === 0 && (
                      <TableRow>
                        <TableCell
                          colSpan={emptyColSpan}
                          className="py-10 text-center text-muted-foreground"
                        >
                          {anyFilter && allStudents.length > 0
                            ? <NoStudentsMatch onClear={clearFilters} className="py-0" />
                            : "No students found."}
                        </TableCell>
                      </TableRow>
                    )}

                    {pageRows.map((s, index) => {
                      const locked = s.status !== "Completed";
                      const lockedReason = "Complete the student's OJT first";
                      const name = formatStudentName(s);

                      return (
                        <TableRow
                          key={s.id}
                          id={`tracking-row-${s.id}`}
                          data-state={
                            selection.isSelected(s.id) ? "selected" : undefined
                          }
                          className={cn(focusId === s.id && "ring-2 ring-primary ring-inset")}
                        >
                          <StudentCells
                            number={offset + index + 1}
                            student={s}
                            onOpen={() => setSummaryId(s.id)}
                            selection={{
                              checked: selection.isSelected(s.id),
                              onChange: () => selection.toggle(s.id),
                            }}
                          />

                          {visibleRequirements.map((r) => (
                            <TableCell key={r.id} className="px-1 py-1">
                              {isNotRequired(s, r.id) ? (
                                <NotRequiredCell
                                  title={r.title}
                                  hasWork={(s.statuses[String(r.id)] ?? "ASSIGNED") !== "ASSIGNED"}
                                  onView={() => setReviewTarget({ student: s, requirement: r })}
                                />
                              ) : (
                              <ReviewStatusCell
                                status={s.statuses[String(r.id)] ?? "ASSIGNED"}
                                title={r.title}
                                pending={pendingCell === `${s.id}-${r.id}`}
                                onChange={(status) =>
                                  void changeStatus(s, r, status)
                                }
                                onView={() =>
                                  setReviewTarget({ student: s, requirement: r })
                                }
                              />
                              )}
                            </TableCell>
                          ))}

                          {showPlacement ? (
                            <>
                              {showMoa && (
                                <TableCell className="px-2 py-0">
                                  <MoaCell
                                    moaStatus={s.moaStatus}
                                    pending={pendingMoa === s.id}
                                    onChange={(value) =>
                                      void changeMoa(s, value)
                                    }
                                  />
                                </TableCell>
                              )}

                              {showStatusCol && (
                                <TableCell className="px-2 py-0">
                                  <PlacementStatusCell
                                    status={s.status}
                                    pending={pendingPlacement === s.id}
                                    onChange={(next) =>
                                      void changePlacement(s, next)
                                    }
                                  />
                                </TableCell>
                              )}

                              {showCompanyCol && (
                                <TableCell className="px-2 py-0">
                                  {s.companyName ? (
                                    <CompanyCell
                                      companyName={s.companyName}
                                      onOpen={() => setAssignTarget(s)}
                                    />
                                  ) : (
                                    <span
                                      className="text-muted-foreground"
                                      title="Set the status to Deployed to assign a company"
                                    >
                                      —
                                    </span>
                                  )}
                                </TableCell>
                              )}

                              {showDepartment && (
                                <TableCell
                                  className="truncate px-2 py-0"
                                  title={s.departmentName ?? ""}
                                >
                                  <DepartmentLabel name={s.departmentName} />
                                </TableCell>
                              )}
                              {showDeployedOn && (
                                <TableCell className="px-2 py-0">
                                  <DeployedOnCell student={s} onEdit={() => setDeployEdit(s)} />
                                </TableCell>
                              )}
                              {showTrainingPeriod && (
                                <TableCell className="px-2 py-0">
                                  <TrainingPeriodCell student={s} onEdit={() => setPeriodEdit(s)} />
                                </TableCell>
                              )}
                            </>
                          ) : showCompletion ? (
                            <>
                              <TableCell className="px-2 py-1">
                                <CompletionCell
                                  status={s.status}
                                  completedDate={s.completedDate}
                                  hasCompany={s.companyName !== null}
                                  onOpen={() => setCompleteTarget(s)}
                                />
                              </TableCell>
                              {showDeployedOn && (
                                <TableCell className="px-2 py-0">
                                  <DeployedOnCell student={s} onEdit={() => setDeployEdit(s)} />
                                </TableCell>
                              )}
                              {showTrainingPeriod && (
                                <TableCell className="px-2 py-0">
                                  <TrainingPeriodCell student={s} onEdit={() => setPeriodEdit(s)} />
                                </TableCell>
                              )}

                              <TableCell className={DIVIDER_CELL} />

                              <TableCell className="px-1 py-1">
                                <DateCell
                                  value={s.hiredDate}
                                  label={`Hired date of ${name}`}
                                  pending={
                                    pendingEmployment === `${s.id}-hiredDate`
                                  }
                                  disabled={locked}
                                  disabledReason={lockedReason}
                                  max={todayIso()}
                                  onSave={(date) =>
                                    saveEmployment(s, "hiredDate", date)
                                  }
                                />
                              </TableCell>

                              <TableCell className="px-1 py-1">
                                <ChoiceCell
                                  value={s.jobRelated}
                                  options={JOB_OPTIONS}
                                  label={`Job related to course of ${name}`}
                                  disabled={locked}
                                  disabledReason={lockedReason}
                                  pending={
                                    pendingEmployment === `${s.id}-jobRelated`
                                  }
                                  onChange={(value) =>
                                    void saveEmployment(s, "jobRelated", value)
                                  }
                                />
                              </TableCell>

                              <TableCell className="px-1 py-1">
                                <ChoiceCell
                                  value={s.employabilityLevel}
                                  options={LEVEL_OPTIONS}
                                  label={`Employability of ${name}`}
                                  disabled={locked}
                                  disabledReason={lockedReason}
                                  pending={
                                    pendingEmployment ===
                                    `${s.id}-employabilityLevel`
                                  }
                                  onChange={(value) =>
                                    void saveEmployment(
                                      s,
                                      "employabilityLevel",
                                      value,
                                    )
                                  }
                                />
                              </TableCell>

                              {showPrediction && (
                                <>
                                  <TableCell className="px-2 py-0">
                                    {s.predictedLevel ? (
                                      <span
                                        className={cn(
                                          "inline-flex h-5 items-center rounded-md border px-1.5 text-[11px] font-medium",
                                          LEVEL_CONFIG[s.predictedLevel].chipClass,
                                        )}
                                      >
                                        {LEVEL_CONFIG[s.predictedLevel].label}
                                      </span>
                                    ) : (
                                      <span className="text-muted-foreground/60">
                                        —
                                      </span>
                                    )}
                                  </TableCell>

                                  <TableCell className="px-2 py-0 text-muted-foreground">
                                    {s.predictionConfidence === null
                                      ? "—"
                                      : `${Number(
                                          s.predictionConfidence,
                                        ).toLocaleString("en-PH", {
                                          maximumFractionDigits: 2,
                                        })}%`}
                                  </TableCell>

                                  <TableCell
                                    className="truncate px-2 py-0 text-muted-foreground"
                                    title={formatLongDate(s.predictedAt)}
                                  >
                                    {formatLongDate(s.predictedAt)}
                                  </TableCell>
                                </>
                              )}

                              <TableCell className="p-0" />
                            </>
                          ) : (
                            <>
                              {showPreStatus && (
                                <TableCell className="px-2 py-0">
                                  <PlacementStatusCell
                                    status={s.status}
                                    pending={pendingPlacement === s.id}
                                    allowed={PRE_STATUSES}
                                    lockedHint="Approve this student in the Initial tab first."
                                    onChange={(next) =>
                                      void changePlacement(s, next, false, undefined, "pre")
                                    }
                                  />
                                </TableCell>
                              )}
                              {showPreCompany && (
                                <TableCell className="truncate px-2 py-0" title={s.companyName ?? ""}>
                                  {s.companyName ?? <span className="text-muted-foreground">—</span>}
                                </TableCell>
                              )}
                              {showPreDepartment && (
                                <TableCell className="truncate px-2 py-0" title={s.departmentName ?? ""}>
                                  <DepartmentLabel name={s.departmentName} />
                                </TableCell>
                              )}
                              <TableCell className="p-0" />
                            </>
                          )}
                        </TableRow>
                      );
                    })}
                  </TableBody>
                </Table>
                </ScrollShadow>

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
              </>
            )}
          </div>
        </>
      )}

      </div>

      {assignTarget && (
        <AssignCompanyDialog
          key={assignTarget.id}
          open
          onOpenChange={(open) => {
            if (!open) setAssignTarget(null);
          }}
          studentId={assignTarget.id}
          studentName={formatStudentName(assignTarget)}
          currentLabel={
            assignTarget.companyName
              ? assignTarget.companyName +
                (assignTarget.departmentName
                  ? ` · ${assignTarget.departmentName}`
                  : "")
              : null
          }
          onAssigned={(assignment) => {
            // Ang may company ay Deployed na
            const target = assignTarget;
            const st = target.status.trim().toLowerCase();
            // Bagong pag-deploy: itanong ang petsa at oras. Ang lipat (Deployed na) ay walang bagong petsa.
            if (st !== "completed" && st !== "deployed") {
              setDeployAsk({
                student: { ...target, companyName: assignment.companyName },
                afterAssign: true,
              });
            }
            updateStudent(assignTarget.id, {
              companyName: assignment.companyName,
              departmentName: assignment.departmentName,
            });
            setNotice(
              `${formatStudentName(assignTarget)} was assigned to ${assignment.companyName}` +
                (assignment.departmentName
                  ? ` · ${assignment.departmentName}`
                  : "") +
                ".",
            );
          }}
          onRemoved={() => {
            // Wala nang company: bumalik sa Approved
            const target = assignTarget;
            if (target.status === "Deployed") {
              void api
                .patch("/coordinator/placement/status", {
                  studentId: target.id,
                  status: "APPROVED",
                  removePlacement: true,
                })
                .then(() => {
                  updateStudent(target.id, { status: "Approved" });
                  return refresh();
                })
                .catch(() => refresh());
            }
            updateStudent(assignTarget.id, {
              companyName: null,
              departmentName: null,
            });
            setNotice(
              `${formatStudentName(assignTarget)} was removed from ${assignTarget.companyName}.`,
            );
          }}
        />
      )}

      <ConfirmDialog
        open={placementConfirm !== null}
        title="Remove from company?"
        description={
          placementConfirm
            ? `${formatStudentName(placementConfirm.student)} is placed in ${placementConfirm.student.companyName}. Setting the status to ${
                PLACEMENT_OPTIONS.find((o) => o.key === placementConfirm.status)?.label
              } removes the student from the company and frees the slot.`
            : ""
        }
        confirmLabel="Remove and set status"
        loading={pendingPlacement !== null}
        onConfirm={() => {
          const target = placementConfirm;
          setPlacementConfirm(null);
          if (target) void changePlacement(target.student, target.status, true);
        }}
        onCancel={() => setPlacementConfirm(null)}
      />

      <DeployDialog
        open={deployAsk !== null}
        onOpenChange={(open) => {
          if (open || !deployAsk) return;
          const ask = deployAsk;
          setDeployAsk(null);
          // Kaka-assign lang ng company at isinara nang walang pinili: i-deploy pa rin (ngayon), gaya ng dati
          if (ask.afterAssign && !deployAskDone.current) void deployNow(ask.student, null);
          deployAskDone.current = false;
        }}
        who={deployAsk ? formatStudentName(deployAsk.student) : "the student"}
        mode="deploy"
        onConfirm={async (deployedAt) => {
          if (!deployAsk) return;
          deployAskDone.current = true;
          await deployNow(deployAsk.student, deployedAt);
        }}
      />

      <DeployDialog
        open={deployEdit !== null}
        onOpenChange={(open) => { if (!open) setDeployEdit(null); }}
        who={deployEdit ? formatStudentName(deployEdit) : "the student"}
        mode="edit"
        initial={deployEdit?.deployedAt ?? null}
        onConfirm={async (deployedAt) => {
          if (!deployEdit) return;
          try {
            const res = await api.patch<{ deployedAt: string }>(
              `/coordinator/students/${deployEdit.id}/deployment`,
              { deployedAt },
            );
            updateStudent(deployEdit.id, { deployedAt: res.data.deployedAt });
            setNotice(`Deploy date updated for ${formatStudentName(deployEdit)}.`);
          } catch (err) {
            throw new Error(getErrorMessage(err, "Couldn't save the deploy date."), { cause: err });
          }
        }}
      />

      <TrainingPeriodDialog
        open={periodEdit !== null}
        onOpenChange={(open) => { if (!open) setPeriodEdit(null); }}
        studentName={periodEdit ? formatStudentName(periodEdit) : "the student"}
        from={periodEdit?.startTrainingDate ?? null}
        to={periodEdit?.endTrainingDate ?? null}
        onSave={async (from, to, reason) => {
          if (!periodEdit) return;
          try {
            await api.patch(`/coordinator/students/${periodEdit.id}/training-period`, { from, to, reason });
            setNotice(`Period of training updated for ${formatStudentName(periodEdit)}.`);
            await refresh();
          } catch (err) {
            throw new Error(getErrorMessage(err, "Couldn't save the period of training."), { cause: err });
          }
        }}
      />

      {completeTarget && (
        <CompleteOjtDialog
          key={completeTarget.id}
          open
          onOpenChange={(open) => {
            if (!open) setCompleteTarget(null);
          }}
          studentId={completeTarget.id}
          studentName={formatStudentName(completeTarget)}
          initialDate={completeTarget.completedDate}
          isEdit={completeTarget.status === "Completed"}
          onCompleted={(result) =>
            updateStudent(completeTarget.id, {
              status: result.status,
              completedDate: result.completedDate,
            })
          }
          onReverted={() =>
            updateStudent(completeTarget.id, {
              status: "Deployed",
              completedDate: null,
              hiredDate: null,
              jobRelated: null,
              employabilityLevel: null,
            })
          }
        />
      )}

      {reviewTarget && (
        <ReviewDialog
          key={`${reviewTarget.student.id}-${reviewTarget.requirement.id}`}
          kind="requirement"
          studentId={reviewTarget.student.id}
          itemId={reviewTarget.requirement.id}
          studentName={formatStudentName(reviewTarget.student)}
          studentCourse={courseLine(reviewTarget.student)}
          itemLabel={reviewTarget.requirement.title}
          initialStatus={
            reviewTarget.student.statuses[String(reviewTarget.requirement.id)] ??
            "ASSIGNED"
          }
          readOnly={
            isNotRequired(reviewTarget.student, reviewTarget.requirement.id)
              ? `${NOT_REQUIRED}. The work turned in earlier is kept, and its status can't be changed.`
              : undefined
          }
          onOpenChange={(open) => {
            if (!open) setReviewTarget(null);
          }}
          onSaved={(result) =>
            applyStatus(
              reviewTarget.student.id,
              reviewTarget.requirement.id,
              result.cell.status,
            )
          }
        />
      )}

      {addRequirementOpen && semesterId !== null && (
        <AddRequirementDialog
          key={`${semesterId}-${type}`}
          open
          onOpenChange={setAddRequirementOpen}
          semesterId={semesterId}
          semesterName={semesterName}
          type={type}
          onAdded={handleRequirementAdded}
        />
      )}
      <StudentSummarySheet studentId={summaryId} onClose={() => setSummaryId(null)} showTrackingLink={false} />
    </DashboardLayout>
  );
}
