import { cn } from "@/lib/utils";
import { stackedTable } from "@/lib/responsive";
import { useCallback, useEffect, useMemo, useState } from "react";
import {
  Archive,
  ArchiveRestore,
  Ellipsis,
  Pencil,
  Plus,
  RotateCcw,
  Search,
  Star,
} from "lucide-react";
import api from "@/lib/api";
import { notify } from "@/lib/notify";
import { getErrorMessage } from "@/lib/errors";
import type { Semester } from "@/types/semester";
import { DashboardLayout } from "@/components/DashboardLayout";
import { PageHeader } from "@/components/PageHeader";
import { DataTablePagination } from "@/components/DataTablePagination";
import { SemesterFormDialog } from "@/components/semesters/SemesterFormDialog";
import { ResetSemesterDialog } from "@/components/semesters/ResetSemesterDialog";
import {
  RESET_COPY,
  filesPendingText,
  lastResetBySemester,
  lastResetText,
  pendingResets,
  resultMessage,
  type ResetItem,
  type ResetResult,
} from "@/lib/semesterReset";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button, buttonVariants } from "@/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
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
import { ConfirmDialog } from "@/components/ConfirmDialog";
import { useOnRefresh } from "@/lib/refresh";
type StatusFilter = "all" | "active" | "archived";

interface ConfirmAction {
  type: "default" | "archive" | "restore";
  semester: Semester;
}

interface Notice {
  type: "success" | "error";
  text: string;
}

function confirmCopy(action: ConfirmAction, currentDefault?: Semester) {
  const name = action.semester.semester;

  if (action.type === "default") {
    return {
      title: "Set as default semester?",
      description: currentDefault
        ? `${name} will become the default semester. ${currentDefault.semester} will no longer be the default.`
        : `${name} will become the default semester.`,
      label: "Set as default",
      success: `${name} is now the default semester.`,
    };
  }

  if (action.type === "archive") {
    return {
      title: "Archive this semester?",
      description: `${name} becomes read-only: coordinators and students can still view and export its records, but nobody can change them. You can unarchive it anytime.`,
      label: "Archive",
      success: `${name} was archived.`,
    };
  }

  return {
    title: "Unarchive this semester?",
    description: `${name} will be moved back to the active list, and its records can be changed again.`,
    label: "Unarchive",
    success: `${name} was unarchived.`,
  };
}

function formatDate(value: string | null) {
  if (!value) return "—";
  return new Date(value).toLocaleDateString("en-PH", {
    year: "numeric",
    month: "short",
    day: "numeric",
  });
}

export default function Semesters() {
  const [semesters, setSemesters] = useState<Semester[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [notice, setNotice] = useState<Notice | null>(null);

  const [search, setSearch] = useState("");
  const [status, setStatus] = useState<StatusFilter>("all");
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(5);

  const [formOpen, setFormOpen] = useState(false);
  const [formKey, setFormKey] = useState(0);
  const [editing, setEditing] = useState<Semester | null>(null);

  const [confirm, setConfirm] = useState<ConfirmAction | null>(null);
  const [confirming, setConfirming] = useState(false);

  // Batch 24: Reset data (director lang)
  const [resetTarget, setResetTarget] = useState<Semester | null>(null);
  const [resets, setResets] = useState<ResetItem[]>([]);
  const [retrying, setRetrying] = useState<number | null>(null);

  const loadSemesters = useCallback(async () => {
    try {
      const res = await api.get<Semester[]>("/semesters");
      setSemesters(res.data);
      setLoadError("");
    } catch (err) {
      setLoadError(getErrorMessage(err, "Failed to load server | semesters."));
    } finally {
      setLoading(false);
    }
  }, []);

  const loadResets = useCallback(async () => {
    try {
      const res = await api.get<ResetItem[]>("/director/semesters/resets");
      setResets(res.data);
    } catch {
      // hindi kritikal: ang listahan ng semester ay gumagana pa rin
    }
  }, []);

  useEffect(() => {
    void loadSemesters();
    void loadResets();
  }, [loadSemesters, loadResets]);
  useOnRefresh(() => {
    void loadSemesters();
    void loadResets();
  });

  useEffect(() => {
    if (!notice) return;
    const timer = setTimeout(() => setNotice(null), 4000);
    return () => clearTimeout(timer);
  }, [notice]);

  const currentDefault = semesters.find((s) => s.isDefault);

  const counts = {
    all: semesters.length,
    active: semesters.filter((s) => !s.isArchived).length,
    archived: semesters.filter((s) => s.isArchived).length,
  };

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return semesters.filter((s) => {
      if (status === "active" && s.isArchived) return false;
      if (status === "archived" && !s.isArchived) return false;
      return !q || s.semester.toLowerCase().includes(q);
    });
  }, [semesters, search, status]);

  const totalPages = Math.max(1, Math.ceil(filtered.length / pageSize));
  const currentPage = Math.min(page, totalPages);
  const pageRows = filtered.slice(
    (currentPage - 1) * pageSize,
    currentPage * pageSize,
  );

  function openAdd() {
    setEditing(null);
    setFormKey((k) => k + 1);
    setFormOpen(true);
  }

  function openEdit(semester: Semester) {
    setEditing(semester);
    setFormKey((k) => k + 1);
    setFormOpen(true);
  }

  async function handleSaved(message: string) {
    await loadSemesters();
    notify.success(message);
  }

  async function handleConfirm() {
    if (!confirm) return;

    const { type, semester } = confirm;
    const copy = confirmCopy(confirm, currentDefault);

    setConfirming(true);
    try {
      await api.patch(`/semesters/${semester.id}/${type}`);
      await loadSemesters();
      notify.success(copy.success);
    } catch (err) {
      setNotice({
        type: "error",
        text: getErrorMessage(err, "Action failed."),
      });
    } finally {
      setConfirming(false);
      setConfirm(null);
    }
  }

  const copy = confirm ? confirmCopy(confirm, currentDefault) : null;

  const lastReset = useMemo(() => lastResetBySemester(resets), [resets]);
  const pending = pendingResets(resets);

  async function handleResetDone(result: ResetResult) {
    setResetTarget(null);
    notify.success(resultMessage(result));
    await Promise.all([loadSemesters(), loadResets()]);
  }

  async function retryFiles(item: ResetItem) {
    setRetrying(item.id);
    try {
      const res = await api.post<ResetResult>(`/director/semesters/resets/${item.id}/retry-files`);
      if (res.data.filesFailed === 0) notify.success("The remaining files were deleted.");
      else
        setNotice({
          type: "error",
          text: `${res.data.filesFailed} file${res.data.filesFailed === 1 ? "" : "s"} still couldn't be deleted. Try again later.`,
        });
      await loadResets();
    } catch (err) {
      setNotice({ type: "error", text: getErrorMessage(err, "Couldn't delete the files. Try again later.") });
    } finally {
      setRetrying(null);
    }
  }

  const filters: { value: StatusFilter; label: string }[] = [
    { value: "all", label: "All" },
    { value: "active", label: "Active" },
    { value: "archived", label: "Archived" },
  ];

  return (
    <DashboardLayout>
      <PageHeader
        title="Semester Management"
        description="Manage school terms and choose which semester is the default."
        actions={
          <Button onClick={openAdd}>
            <Plus className="h-4 w-4" />
            Add Semester
          </Button>
        }
      />

      {notice && (
        <Alert
          variant={notice.type === "error" ? "destructive" : "default"}
          className="mb-4"
        >
          <AlertDescription>{notice.text}</AlertDescription>
        </Alert>
      )}

      {pending.map((item) => (
        <Alert key={item.id} variant="destructive" className="mb-4">
          <AlertDescription className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
            {filesPendingText(item)}
            <Button
              variant="outline"
              size="sm"
              disabled={retrying === item.id}
              onClick={() => void retryFiles(item)}
            >
              {retrying === item.id ? "Trying…" : "Try again"}
            </Button>
          </AlertDescription>
        </Alert>
      ))}

      {loadError && (
        <Alert variant="destructive" className="mb-4">
          <AlertDescription className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
            {loadError}
            <Button
              variant="outline"
              size="sm"
              onClick={() => void loadSemesters()}
            >
              Retry
            </Button>
          </AlertDescription>
        </Alert>
      )}

      <div className="rounded-xl border bg-card">
        <div className="flex flex-col gap-3 p-4 sm:flex-row sm:items-center sm:justify-between">
          <div className="relative w-full sm:max-w-xs">
            <Search className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" />
            <Input
              placeholder="Search semester..."
              className="pl-9"
              value={search}
              onChange={(e) => {
                setSearch(e.target.value);
                setPage(1);
              }}
            />
          </div>

          <div className="flex flex-wrap items-center gap-1">
            {filters.map((f) => (
              <Button
                key={f.value}
                type="button"
                size="sm"
                variant={status === f.value ? "default" : "outline"}
                onClick={() => {
                  setStatus(f.value);
                  setPage(1);
                }}
              >
                {f.label} ({counts[f.value]})
              </Button>
            ))}
          </div>
        </div>

        <Table className={cn(stackedTable, "max-md:px-3 max-md:pb-3")}>
          <TableHeader>
            <TableRow>
              <TableHead>Semester</TableHead>
              <TableHead>Status</TableHead>
              <TableHead>Created</TableHead>
              <TableHead className="w-12 text-right">Actions</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {loading &&
              Array.from({ length: 5 }).map((_, i) => (
                <TableRow key={i}>
                  <TableCell colSpan={4}>
                    <Skeleton className="h-6 w-full" />
                  </TableCell>
                </TableRow>
              ))}

            {!loading && pageRows.length === 0 && (
              <TableRow>
                <TableCell
                  colSpan={4}
                  className="max-md:text-center! py-10 text-center text-muted-foreground"
                >
                  No semesters found.
                </TableCell>
              </TableRow>
            )}

            {!loading &&
              pageRows.map((s) => (
                <TableRow key={s.id}>
                  <TableCell className="max-md:pr-10! font-medium">
                    <div className="flex items-center gap-2">
                      {s.semester}
                      {s.isDefault && (
                        <Badge>
                          <Star className="h-3 w-3" />
                          Default
                        </Badge>
                      )}
                    </div>
                    {lastReset.get(s.id) && (
                      <p className="mt-0.5 text-xs font-normal text-muted-foreground">
                        {lastResetText(lastReset.get(s.id)!)}
                      </p>
                    )}
                  </TableCell>
                  <TableCell data-label="Status">
                    <Badge variant={s.isArchived ? "outline" : "secondary"}>
                      {s.isArchived ? "Archived" : "Active"}
                    </Badge>
                  </TableCell>
                  <TableCell data-label="Created" className="text-muted-foreground">
                    {formatDate(s.createdAt)}
                  </TableCell>
                  <TableCell className="max-md:absolute max-md:top-2 max-md:right-2 max-md:w-auto! max-md:p-0! text-right">
                    <DropdownMenu>
                      <DropdownMenuTrigger
                        className={buttonVariants({
                          variant: "ghost",
                          size: "icon",
                        })}
                        aria-label="Row actions"
                      >
                        <Ellipsis className="h-4 w-4" />
                      </DropdownMenuTrigger>
                      <DropdownMenuContent align="end">
                        <DropdownMenuItem
                          className="gap-2"
                          onClick={() => openEdit(s)}
                        >
                          <Pencil className="h-4 w-4" />
                          Edit
                        </DropdownMenuItem>

                        {!s.isDefault && !s.isArchived && (
                          <DropdownMenuItem
                            className="gap-2"
                            onClick={() =>
                              setConfirm({ type: "default", semester: s })
                            }
                          >
                            <Star className="h-4 w-4" />
                            Set as default
                          </DropdownMenuItem>
                        )}

                        {!s.isArchived && !s.isDefault && (
                          <DropdownMenuItem
                            className="gap-2"
                            onClick={() =>
                              setConfirm({ type: "archive", semester: s })
                            }
                          >
                            <Archive className="h-4 w-4" />
                            Archive
                          </DropdownMenuItem>
                        )}

                        {s.isArchived && (
                          <DropdownMenuItem
                            className="gap-2"
                            onClick={() =>
                              setConfirm({ type: "restore", semester: s })
                            }
                          >
                            <ArchiveRestore className="h-4 w-4" />
                            Unarchive
                          </DropdownMenuItem>
                        )}

                        <DropdownMenuSeparator />
                        <DropdownMenuItem
                          variant="destructive"
                          className="gap-2"
                          onClick={() => setResetTarget(s)}
                        >
                          <RotateCcw className="h-4 w-4" />
                          {RESET_COPY.menu}
                        </DropdownMenuItem>
                      </DropdownMenuContent>
                    </DropdownMenu>
                  </TableCell>
                </TableRow>
              ))}
          </TableBody>
        </Table>

        <DataTablePagination
          page={currentPage}
          pageSize={pageSize}
          total={filtered.length}
          onPageChange={setPage}
          onPageSizeChange={(size) => {
            setPageSize(size);
            setPage(1);
          }}
        />
      </div>

      <SemesterFormDialog
        key={formKey}
        open={formOpen}
        onOpenChange={setFormOpen}
        semester={editing}
        onSaved={(message) => void handleSaved(message)}
      />

      <ResetSemesterDialog
        key={resetTarget?.id ?? "none"}
        semester={resetTarget}
        onClose={() => setResetTarget(null)}
        onDone={(r) => void handleResetDone(r)}
      />

      <ConfirmDialog
        open={confirm !== null}
        title={copy?.title ?? ""}
        description={copy?.description ?? ""}
        confirmLabel={copy?.label ?? ""}
        loading={confirming}
        onConfirm={() => void handleConfirm()}
        onCancel={() => setConfirm(null)}
      />
    </DashboardLayout>
  );
}
