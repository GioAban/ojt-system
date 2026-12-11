import { useCallback, useEffect, useMemo, useRef, useState, type DragEvent } from "react";
import { Link } from "react-router-dom";
import axios from "axios";
import { ArrowLeft, Download, FileSpreadsheet, Sparkles, Upload, WifiOff } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { cn } from "@/lib/utils";
import { downloadFile } from "@/lib/download";
import { downloadText, toCsv } from "@/lib/safeCsv";
import { NATURE_NOT_SPECIFIED } from "@/lib/company";
import {
  CHUNK, FIELDS, FIELD_LABELS, MAX_ROWS, REQUIRED_FIELDS, RESULT_HEADERS, applyBulk, canIncludeDuplicate, chunks,
  forServer, resultRows, statuses, undo,
  type CommitItem, type Existing, type Field, type Nature, type ReviewRow, type RuleRow, type Status, type UndoEntry,
} from "@/lib/companyImport";
import { suggestNatureId } from "@/lib/companyImportNature";
import { fixCase } from "@/lib/companyImportCase";
import { useSemester } from "@/contexts/semesterContext";
import { useConnection } from "@/offline/connection";
import { useIsMobile } from "@/hooks/use-mobile";
import { DashboardLayout } from "@/components/DashboardLayout";
import { PageHeader } from "@/components/PageHeader";
import { DataTablePagination } from "@/components/DataTablePagination";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button, buttonVariants } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { Progress } from "@/components/ui/progress";
import { ReviewTable } from "@/components/companies/import/ReviewTable";
import { ReviewCards } from "@/components/companies/import/ReviewCards";
import { RowSheet } from "@/components/companies/import/RowSheet";
import { BulkActions } from "@/components/companies/import/BulkActions";
import { ConfirmImportDialog, type ImportCounts } from "@/components/companies/import/ConfirmImportDialog";
import { STATUS_LABEL, type BulkAction } from "@/lib/companyImportView";

const BASE = "/coordinator/companies/import";
const HTE = "/coordinator/host-training-establishments";

interface ReadResult {
  fileName: string;
  sheetName: string | null;
  headers: string[];
  samples: string[][];
  mapping: Partial<Record<Field, number>>;
  unmatched: string[];
  needsMapping: boolean;
  ansi: boolean;
  warning: string | null;
  totalRows: number;
  rows: (Omit<RuleRow, "natureText"> & { natureText: string | null })[];
  natures: Nature[];
  existing: Existing[];
}

interface CommitResult { results: CommitItem[]; created: number; skipped: number; failed: number }

type StatusFilter = "all" | Status;

const STEPS = ["File", "Columns", "Review", "Done"];

function toReview(r: ReadResult["rows"][number]): ReviewRow {
  const s = (v: string | null | undefined) => v ?? "";
  return {
    line: r.line, name: s(r.name), address: s(r.address), supervisorName: s(r.supervisorName),
    supervisorPosition: s(r.supervisorPosition), contactNumber: s(r.contactNumber), natureId: r.natureId ?? null,
    natureText: s(r.natureText), natureOther: s(r.natureOther), slots: s(r.slots), supervisorContact: s(r.supervisorContact),
    supervisorEmail: s(r.supervisorEmail), keepName: false, keepSupervisor: false, allowSimilar: false,
    moaStart: s(r.moaStart), moaExpiration: s(r.moaExpiration),
    id: `r${r.line}`, natureSuggested: false, excluded: false,
  };
}

/**
 * Batch 35: import ng listahan ng company (HTE) sa napiling semester. Walang sine-save hangga't hindi pinipindot ang
 * Import sa dulo ng review; ang mga row ay nasa memory lang ng browser. Ang server ay sinusuri ulit ang bawat row.
 */
export default function CompanyImport() {
  const { semesterId, semester, readOnly } = useSemester();
  const { online } = useConnection();
  const mobile = useIsMobile();
  const fileInput = useRef<HTMLInputElement>(null);

  const [step, setStep] = useState(1);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [dragging, setDragging] = useState(false);
  const [file, setFile] = useState<File | null>(null);
  const [read, setRead] = useState<ReadResult | null>(null);
  const [mapping, setMapping] = useState<Partial<Record<Field, string>>>({});
  const [rows, setRows] = useState<ReviewRow[]>([]);
  const [history, setHistory] = useState<UndoEntry[]>([]);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [statusFilter, setStatusFilter] = useState<StatusFilter>("all");
  const [natureFilter, setNatureFilter] = useState("any");
  const [query, setQuery] = useState("");
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(50);
  const [editing, setEditing] = useState<string | null>(null);
  const [confirming, setConfirming] = useState(false);
  const [importId] = useState(() => (crypto.randomUUID ? crypto.randomUUID() : String(Date.now())));
  const [progress, setProgress] = useState<{ done: number; total: number; nextChunk: number } | null>(null);
  const [paused, setPaused] = useState("");
  const [results, setResults] = useState<CommitItem[]>([]);

  const natures = useMemo(() => read?.natures ?? [], [read]);
  const existing = useMemo(() => read?.existing ?? [], [read]);
  const checked = useMemo(() => statuses(rows, existing, natures), [rows, existing, natures]);
  const statusOf = useCallback((id: string) => checked.get(id), [checked]);
  const ready = useMemo(() => rows.filter((r) => checked.get(r.id)?.status === "READY"), [rows, checked]);

  // Babala kapag aalis habang may hindi pa na-import na review
  useEffect(() => {
    if (step !== 3 || rows.length === 0) return;
    const warn = (e: BeforeUnloadEvent) => { e.preventDefault(); };
    window.addEventListener("beforeunload", warn);
    return () => window.removeEventListener("beforeunload", warn);
  }, [step, rows.length]);

  async function readFile(f: File, chosen?: Partial<Record<Field, string>>) {
    if (semesterId === null) return;
    setError("");
    if (f.size > 2 * 1024 * 1024) {
      setError(`This file is ${(f.size / 1024 / 1024).toFixed(1)} MB. The limit is 2 MB. Save it as .xlsx or .csv with only the company columns.`);
      return;
    }
    setBusy(true);
    try {
      const form = new FormData();
      form.append("file", f);
      form.append("semesterId", String(semesterId));
      if (chosen) {
        const m = Object.entries(chosen).filter(([, v]) => v !== "" && v !== undefined).map(([k, v]) => `${k}:${v}`).join(",");
        form.append("mapping", m);
      }
      const res = await api.post<ReadResult>(`${BASE}/read`, form, { timeout: 2 * 60_000 });
      setFile(f);
      setRead(res.data);
      if (!chosen) {
        const m: Partial<Record<Field, string>> = {};
        for (const [k, v] of Object.entries(res.data.mapping)) m[k as Field] = String(v);
        setMapping(m);
      }
      if (res.data.needsMapping) { setStep(2); return; }
      setRows(res.data.rows.map(toReview));
      setHistory([]);
      setSelected(new Set());
      setPage(1);
      setStep(3);
    } catch (err) {
      setError(getErrorMessage(err, "We couldn't read this file. Please try again."));
    } finally {
      setBusy(false);
      if (fileInput.current) fileInput.current.value = "";
    }
  }

  function onDrop(e: DragEvent) {
    e.preventDefault();
    setDragging(false);
    const f = e.dataTransfer.files?.[0];
    if (f) void readFile(f);
  }

  // ---------------------------------------------------------------- review

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    return rows.filter((r) => {
      const s = checked.get(r.id)?.status;
      if (statusFilter !== "all" && s !== statusFilter) return false;
      if (natureFilter === "none" && r.natureId != null) return false;
      if (natureFilter === "suggested" && !(r.natureSuggested && r.natureId != null)) return false;
      if (/^\d+$/.test(natureFilter) && (r.natureId !== Number(natureFilter) || r.natureSuggested)) return false;
      return !q || `${r.line} ${r.name} ${r.address} ${r.supervisorName} ${r.supervisorPosition}`.toLowerCase().includes(q);
    });
  }, [rows, checked, statusFilter, natureFilter, query]);
  const pageCount = Math.max(1, Math.ceil(visible.length / pageSize));
  const current = Math.min(page, pageCount);
  const shown = visible.slice((current - 1) * pageSize, current * pageSize);
  const pageAllSelected = shown.length > 0 && shown.every((r) => selected.has(r.id));
  const allVisibleSelected = visible.length > 0 && visible.every((r) => selected.has(r.id));

  const counts = useMemo(() => {
    const c: Record<Status, number> = { READY: 0, ATTENTION: 0, DUPLICATE: 0, EXCLUDED: 0 };
    for (const r of rows) c[checked.get(r.id)?.status ?? "READY"]++;
    return c;
  }, [rows, checked]);

  function toggle(id: string) {
    setSelected((s) => { const n = new Set(s); if (n.has(id)) n.delete(id); else n.add(id); return n; });
  }
  function togglePage() {
    setSelected((s) => {
      const n = new Set(s);
      if (pageAllSelected) shown.forEach((r) => n.delete(r.id));
      else shown.forEach((r) => n.add(r.id));
      return n;
    });
  }

  function patch(id: string, p: Partial<ReviewRow>) {
    setRows((rs) => rs.map((r) => (r.id === id ? { ...r, ...p } : r)));
  }

  const preview = useCallback((row: ReviewRow) => {
    const s = statuses(rows.map((r) => (r.id === row.id ? row : r)), existing, natures);
    return s.get(row.id) ?? { line: row.line, status: "READY" as Status, messages: [] };
  }, [rows, existing, natures]);

  function split(row: ReviewRow, names: string[]) {
    setRows((rs) => rs.flatMap((r) => (r.id !== row.id ? [r]
      : names.map((n, i) => ({ ...row, id: `${row.id}-${i + 1}`, name: n, keepName: false, allowSimilar: false })))));
    setEditing(null);
    notify.success(`Split into ${names.length} rows. Check the address and supervisor of each.`);
  }

  function bulk(ids: Set<string>, label: string, change: (r: ReviewRow) => ReviewRow | null) {
    const st = applyBulk(rows, ids, label, change, history);
    setRows(st.rows);
    setHistory(st.history);
  }

  function onAction(a: BulkAction) {
    const ids = new Set(rows.filter((r) => selected.has(r.id)).map((r) => r.id));
    const n = ids.size;
    switch (a.kind) {
      case "setNature":
        return bulk(ids, `Set nature (${n})`, (r) => ({ ...r, natureId: a.natureId, natureOther: a.natureOther, natureText: "", natureSuggested: false }));
      case "clearNature":
        return bulk(ids, `Clear nature (${n})`, (r) => ({ ...r, natureId: null, natureOther: "", natureText: "", natureSuggested: false }));
      case "confirmSuggestions": {
        const s = new Set([...ids].filter((id) => { const r = rows.find((x) => x.id === id); return r?.natureSuggested && r.natureId != null; }));
        return bulk(s, `Confirm suggestions (${s.size})`, (r) => ({ ...r, natureSuggested: false }));
      }
      case "include": {
        let blocked = 0;
        bulk(ids, `Include (${n})`, (r) => {
          const c = checked.get(r.id);
          if (c?.status === "EXCLUDED") return { ...r, excluded: false };
          if (c?.status === "DUPLICATE") {
            if (canIncludeDuplicate(c)) return { ...r, allowSimilar: true };
            blocked++;
          }
          return r;
        });
        if (blocked) notify.error(`${blocked} row${blocked === 1 ? " has" : "s have"} exactly the same name as another, so ${blocked === 1 ? "it stays" : "they stay"} skipped.`);
        return;
      }
      case "exclude":
        return bulk(ids, `Exclude (${n})`, (r) => ({ ...r, excluded: true }));
      case "remove":
        bulk(ids, `Remove (${n})`, () => null);
        setSelected(new Set());
        return;
      case "setSlots":
        return bulk(ids, a.slots ? `Set slots (${n})` : `Clear slots (${n})`, (r) => ({ ...r, slots: a.slots }));
      case "fixCase":
        return bulk(ids, `Fix capitalisation (${n})`, (r) => {
          const next = { ...r };
          for (const f of a.fields) next[f] = fixCase(r[f]);
          return next;
        });
    }
  }

  function suggestNatures() {
    const picks = new Map<string, number>();
    for (const r of rows) {
      if (r.natureId != null || r.natureText.trim()) continue;
      const id = suggestNatureId(r.name, natures);
      if (id != null) picks.set(r.id, id);
    }
    if (picks.size === 0) {
      notify.success("No suggestions. When in doubt, the nature stays blank.");
      return;
    }
    bulk(new Set(picks.keys()), `Suggest nature (${picks.size})`, (r) => ({ ...r, natureId: picks.get(r.id)!, natureSuggested: true, natureOther: "" }));
    notify.success(`${picks.size} suggested. They aren't saved until you confirm them.`);
  }

  function doUndo() {
    const st = undo(rows, history);
    setRows(st.rows);
    setHistory(st.history);
  }

  const importCounts: ImportCounts = {
    ready: counts.READY, duplicate: counts.DUPLICATE, excluded: counts.EXCLUDED, attention: counts.ATTENTION,
    withSlots: ready.filter((r) => r.slots.trim()).length,
    unconfirmed: ready.filter((r) => r.natureSuggested && r.natureId != null).length,
  };

  // ---------------------------------------------------------------- import

  async function runImport(from = 0) {
    if (semesterId === null) return;
    setConfirming(false);
    const send = ready.map(forServer);
    const parts = chunks(send, CHUNK);
    setPaused("");
    setProgress({ done: from * CHUNK, total: send.length, nextChunk: from });
    let all = from === 0 ? [] : results;
    for (let i = from; i < parts.length; i++) {
      try {
        const res = await api.post<CommitResult>(`${BASE}/commit`, { semesterId, importId, rows: parts[i] }, { timeout: 2 * 60_000 });
        all = [...all, ...res.data.results];
        setResults(all);
        setProgress({ done: Math.min((i + 1) * CHUNK, send.length), total: send.length, nextChunk: i + 1 });
      } catch (err) {
        const done = Math.min(i * CHUNK, send.length);
        setPaused(axios.isAxiosError(err) && !err.response
          ? `Connection lost. ${done} of ${send.length} saved. Nothing is lost: press Retry.`
          : `${getErrorMessage(err, "Couldn't import.")} ${done} of ${send.length} saved.`);
        return;
      }
    }
    const local: CommitItem[] = rows.filter((r) => checked.get(r.id)?.status !== "READY").map((r) => {
      const c = checked.get(r.id);
      const reason = c?.status === "EXCLUDED" ? "Excluded by you."
        : c?.status === "DUPLICATE" ? `Duplicate. ${c.messages[0]?.text ?? ""}`.trim()
          : `Needs attention. ${c?.messages[0]?.text ?? ""}`.trim();
      return { line: r.line, name: r.name, result: "SKIPPED", companyId: null, reason };
    });
    setResults([...all, ...local].sort((a, b) => a.line - b.line));
    setProgress(null);
    setStep(4);
  }

  const created = results.filter((r) => r.result === "CREATED").length;
  const failed = results.filter((r) => r.result === "FAILED");

  const offline = !online && (
    <Alert className="mb-4">
      <WifiOff aria-hidden />
      <AlertDescription>You're offline. Importing needs an internet connection.</AlertDescription>
    </Alert>
  );

  return (
    <DashboardLayout>
      <PageHeader
        title="Import companies"
        description={semester ? `Into ${semester.semester}, as your companies. Nothing is saved until you press Import.` : undefined}
        actions={<Link to={HTE} className={buttonVariants({ variant: "outline" })}><ArrowLeft className="h-4 w-4" /> Host Training Estab.</Link>}
      />
      <ol className="mb-4 flex flex-wrap gap-2 text-xs" aria-label="Steps">
        {STEPS.map((s, i) => (
          <li key={s} aria-current={step === i + 1 ? "step" : undefined}
            className={cn("rounded-full border px-3 py-1", step === i + 1 ? "border-primary bg-primary text-primary-foreground" : "text-muted-foreground")}>
            {i + 1}. {s}
          </li>
        ))}
      </ol>
      {offline}
      {readOnly && (
        <Alert className="mb-4"><AlertDescription>This semester is archived. Choose an active semester to import companies.</AlertDescription></Alert>
      )}
      {error && <Alert variant="destructive" className="mb-4"><AlertDescription>{error}</AlertDescription></Alert>}

      {step === 1 && (
        <div className="flex flex-col gap-4">
          <section className="rounded-xl border p-4 text-sm">
            <h2 className="mb-2 font-semibold">How to</h2>
            <ol className="list-decimal space-y-1 pl-5 text-muted-foreground">
              <li>Use your list as it is, or download the template.</li>
              <li>One company per row. Save it as .xlsx or .csv and upload it here.</li>
              <li>Review the rows. Nothing is saved until you press Import.</li>
            </ol>
            <p className="mt-3"><span className="font-medium">Needed:</span> Name of HTE/ Industry Partner, Address/Location, Contact Person (the immediate supervisor).</p>
            <p><span className="font-medium">Optional:</span> Position, Company contact number, Nature, Slots, Supervisor contact number, Supervisor email, MOA start, MOA expiration (write dates as 2026-10-30). A "No" column is ignored.</p>
            <div className="mt-3 flex flex-wrap gap-2">
              <Button type="button" variant="outline" size="sm"
                onClick={() => downloadFile(`${BASE}/template.xlsx`, {}, "company-import-template.xlsx").catch((e: Error) => notify.error(e.message))}>
                <Download className="h-4 w-4" /> Template (.xlsx)
              </Button>
              <Button type="button" variant="outline" size="sm"
                onClick={() => downloadFile(`${BASE}/template.csv`, {}, "company-import-template.csv").catch((e: Error) => notify.error(e.message))}>
                <Download className="h-4 w-4" /> Template (.csv)
              </Button>
            </div>
          </section>
          <div onDragOver={(e) => { e.preventDefault(); setDragging(true); }} onDragLeave={() => setDragging(false)} onDrop={onDrop}
            className={cn("flex flex-col items-center gap-3 rounded-xl border-2 border-dashed p-6 text-center text-sm",
              dragging ? "border-primary bg-primary/5" : "border-muted-foreground/30")}>
            <FileSpreadsheet className="h-8 w-8 text-muted-foreground" aria-hidden />
            <p className="hidden sm:block">Drop your file here, or</p>
            <input ref={fileInput} type="file" accept=".xlsx,.csv" className="sr-only" id="company-import-file"
              onChange={(e) => { const f = e.target.files?.[0]; if (f) void readFile(f); }} />
            <Button type="button" disabled={busy || !online || semesterId === null || readOnly} onClick={() => fileInput.current?.click()}>
              <Upload className="h-4 w-4" /> {busy ? "Reading…" : "Choose file"}
            </Button>
            <p className="text-xs text-muted-foreground">.xlsx or .csv, up to 2 MB and {MAX_ROWS} companies</p>
          </div>
        </div>
      )}

      {step === 2 && read && (
        <section className="flex flex-col gap-4 rounded-xl border p-4 text-sm">
          <div>
            <h2 className="font-semibold">Match the columns</h2>
            <p className="text-muted-foreground">We couldn't find every needed column in {read.fileName}. Choose which column holds each one.</p>
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            {FIELDS.map((f) => (
              <label key={f} className="flex flex-col gap-1.5">
                <span className="font-medium">{FIELD_LABELS[f]}{REQUIRED_FIELDS.includes(f) && <span className="text-destructive" aria-hidden> *</span>}</span>
                <NativeSelect className="w-full" value={mapping[f] ?? ""} onChange={(e) => setMapping((m) => ({ ...m, [f]: e.target.value }))}>
                  <NativeSelectOption value="">Not in the file</NativeSelectOption>
                  {read.headers.map((h, i) => (
                    <NativeSelectOption key={i} value={String(i)}>
                      {h || `Column ${i + 1}`}{read.samples[0]?.[i] ? ` (e.g. ${read.samples[0][i].slice(0, 30)})` : ""}
                    </NativeSelectOption>
                  ))}
                </NativeSelect>
              </label>
            ))}
          </div>
          <div className="flex flex-wrap gap-2">
            <Button type="button" variant="outline" onClick={() => setStep(1)}>Back</Button>
            <Button type="button" disabled={busy || !file || REQUIRED_FIELDS.some((f) => !mapping[f])}
              onClick={() => file && void readFile(file, mapping)}>{busy ? "Reading…" : "Continue"}</Button>
          </div>
        </section>
      )}

      {step === 3 && read && (
        <section className="flex flex-col gap-3">
          {read.warning && <Alert><AlertDescription>{read.warning}</AlertDescription></Alert>}
          <p className="text-sm text-muted-foreground">
            {read.fileName}: {rows.length} rows · <span className="text-foreground">{counts.READY} Ready</span> · {counts.ATTENTION} Needs attention ·{" "}
            {counts.DUPLICATE} Duplicate · {counts.EXCLUDED} Excluded
          </p>
          <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
            <NativeSelect aria-label="Filter by status" value={statusFilter} onChange={(e) => { setStatusFilter(e.target.value as StatusFilter); setPage(1); }}>
              <NativeSelectOption value="all">All rows ({rows.length})</NativeSelectOption>
              {(["READY", "ATTENTION", "DUPLICATE", "EXCLUDED"] as Status[]).map((s) => (
                <NativeSelectOption key={s} value={s}>{STATUS_LABEL[s]} ({counts[s]})</NativeSelectOption>
              ))}
            </NativeSelect>
            <NativeSelect aria-label="Filter by nature" value={natureFilter} onChange={(e) => { setNatureFilter(e.target.value); setPage(1); }}>
              <NativeSelectOption value="any">Any nature</NativeSelectOption>
              <NativeSelectOption value="none">{NATURE_NOT_SPECIFIED}</NativeSelectOption>
              <NativeSelectOption value="suggested">Suggested</NativeSelectOption>
              {natures.map((n) => <NativeSelectOption key={n.id} value={String(n.id)}>{n.name}</NativeSelectOption>)}
            </NativeSelect>
            <Input aria-label="Search rows" placeholder="Search company, address, supervisor…" className="sm:max-w-xs"
              value={query} onChange={(e) => { setQuery(e.target.value); setPage(1); }} />
            <Button type="button" variant="outline" className="sm:ml-auto" onClick={suggestNatures}>
              <Sparkles className="h-4 w-4" /> Suggest nature
            </Button>
          </div>

          {(pageAllSelected || allVisibleSelected) && visible.length > shown.length && (
            <div className="rounded-lg bg-muted/60 p-2 text-center text-sm">
              {allVisibleSelected ? (
                <>All {visible.length} matching rows are selected. <button type="button" className="font-medium text-primary underline" onClick={() => setSelected(new Set())}>Clear selection</button></>
              ) : (
                <>All {shown.length} on this page are selected.{" "}
                  <button type="button" className="font-medium text-primary underline"
                    onClick={() => setSelected((s) => new Set([...s, ...visible.map((r) => r.id)]))}>
                    Select all {visible.length} matching
                  </button></>
              )}
            </div>
          )}
          {mobile && visible.length > 0 && (
            <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" className="h-5 w-5 accent-primary" checked={allVisibleSelected}
                onChange={() => setSelected(allVisibleSelected ? new Set() : new Set(visible.map((r) => r.id)))} />
              Select all {visible.length} matching
            </label>
          )}

          {visible.length === 0 ? (
            <p className="rounded-xl border p-6 text-center text-sm text-muted-foreground">No rows match the filter.</p>
          ) : mobile ? (
            <ReviewCards rows={shown} statusOf={statusOf} natures={natures} selected={selected} onToggle={toggle} onOpen={setEditing} />
          ) : (
            <ReviewTable rows={shown} statusOf={statusOf} natures={natures} selected={selected} pageAllSelected={pageAllSelected}
              onToggle={toggle} onTogglePage={togglePage} onPatch={patch} onOpen={setEditing} />
          )}
          {visible.length > 0 && (
            <DataTablePagination page={current} pageSize={pageSize} total={visible.length} pageSizeOptions={[25, 50, 100]}
              onPageChange={setPage} onPageSizeChange={(n: number) => { setPageSize(n); setPage(1); }} />
          )}

          {progress && (
            <div className="flex flex-col gap-2 rounded-xl border p-3 text-sm">
              <span>Saving {progress.done} of {progress.total}…</span>
              <Progress value={progress.total ? (progress.done / progress.total) * 100 : 0} />
            </div>
          )}
          {paused && (
            <Alert variant="destructive">
              <AlertDescription className="flex flex-wrap items-center gap-2">
                {paused}
                <Button type="button" size="sm" onClick={() => void runImport(progress?.nextChunk ?? 0)}>Retry</Button>
              </AlertDescription>
            </Alert>
          )}

          <div className="flex flex-wrap gap-2">
            <Button type="button" variant="outline" disabled={Boolean(progress)} onClick={() => setStep(1)}>Back</Button>
            <Button type="button" disabled={counts.READY === 0 || Boolean(progress) || !online || readOnly} onClick={() => setConfirming(true)}>
              Import {counts.READY} {counts.READY === 1 ? "company" : "companies"}
            </Button>
          </div>

          <BulkActions selectedRows={rows.filter((r) => selected.has(r.id))} natures={natures} mobile={mobile}
            undoLabel={history.length ? history[history.length - 1].label : null} onUndo={doUndo}
            onClear={() => setSelected(new Set())} onAction={onAction} />
        </section>
      )}

      {step === 4 && (
        <section className="flex flex-col gap-4">
          <Alert>
            <AlertDescription>
              {created} {created === 1 ? "company" : "companies"} imported. {failed.length > 0 ? `${failed.length} couldn't be saved. ` : ""}
              {results.length - created - failed.length} skipped. Imported companies show "Update address" until you pick the address from the list; those without slots show "No slots yet".
            </AlertDescription>
          </Alert>
          {failed.length > 0 && (
            <div className="rounded-xl border p-3 text-sm">
              <h2 className="mb-2 font-semibold">Couldn't be saved</h2>
              <ul className="flex flex-col gap-1">
                {failed.map((f) => <li key={`${f.line}-${f.name}`}><span className="text-muted-foreground">Line {f.line}:</span> {f.name || "No name"}. {f.reason}</li>)}
              </ul>
            </div>
          )}
          <div className="flex flex-wrap gap-2">
            <Button type="button" variant="outline" onClick={() => downloadText(toCsv(RESULT_HEADERS, resultRows(results)), "company-import-result.csv")}>
              <Download className="h-4 w-4" /> Download results (.csv)
            </Button>
            <Link to={HTE} className={buttonVariants()}>Back to Host Training Estab.</Link>
          </div>
        </section>
      )}

      {editing && (() => {
        const row = rows.find((r) => r.id === editing);
        if (!row) return null;
        return (
          <RowSheet key={row.id} row={row} side={mobile ? "bottom" : "right"} natures={natures} preview={preview}
            onClose={() => setEditing(null)} onSplit={split}
            onSave={(r) => { setRows((rs) => rs.map((x) => (x.id === r.id ? r : x))); setEditing(null); }} />
        );
      })()}
      {confirming && (
        <ConfirmImportDialog counts={importCounts} semesterName={semester?.semester ?? ""} onClose={() => setConfirming(false)}
          onConfirm={() => void runImport(0)} />
      )}
    </DashboardLayout>
  );
}
