import { useMemo, useRef, useState, type DragEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import axios from "axios";
import { ArrowLeft, Copy, Download, FileSpreadsheet, KeyRound, Upload, WifiOff } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { cn } from "@/lib/utils";
import { downloadFile } from "@/lib/download";
import { downloadText } from "@/lib/safeCsv";
import {
  CHUNK, IMPORT_FIELDS, SUBJECT_REQUIRED, chunks, classMessage, missingRequired, resultCsv, rowsFromRead,
  type CheckResult, type CheckedRow, type CommitItem, type CommitResult, type ImportRow, type Mapping, type ReadResult,
} from "@/lib/studentImport";
import { useSemester } from "@/contexts/semesterContext";
import { useConnection } from "@/offline/connection";
import { subjectCodeError } from "@/lib/students";
import { DashboardLayout } from "@/components/DashboardLayout";
import { PageHeader } from "@/components/PageHeader";
import { DataTablePagination } from "@/components/DataTablePagination";
import { ImportFixSheet, ImportSteps, StatusText } from "@/components/students/import/ImportParts";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button, buttonVariants } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { Progress } from "@/components/ui/progress";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";

const BASE = "/coordinator/student-management/import";
type Filter = "all" | "errors" | "warnings" | "skipped";

/**
 * Batch 16: import ng listahan ng klase (Excel/CSV) sa napiling semester. Isang beses ina-upload ang file; ang
 * pagsusuri at pag-import ay JSON rows, at ang pag-import ay tig-50 na may Retry (walang dobleng nagagawa).
 * Ang mga row ay nasa memory lang (wala sa device storage).
 */
export default function StudentImport() {
  const navigate = useNavigate();
  const { semesterId, semester } = useSemester();
  const { online } = useConnection();
  const fileInput = useRef<HTMLInputElement>(null);

  const [step, setStep] = useState<1 | 2 | 3 | 4>(1);
  // Batch 16: ang Subject code ng klase (kailangan bago pumili ng file); nananatili kapag bumalik (Back)
  const [subjectCode, setSubjectCode] = useState("");
  const [subjectTouched, setSubjectTouched] = useState(false);
  const subjectProblem = !subjectCode.trim() ? SUBJECT_REQUIRED : subjectCodeError(subjectCode);
  const subjectReady = !subjectProblem;
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [dragging, setDragging] = useState(false);
  const [read, setRead] = useState<ReadResult | null>(null);
  const [mapping, setMapping] = useState<Mapping>({});
  const [rows, setRows] = useState<ImportRow[]>([]);
  const [skipped, setSkipped] = useState<Set<number>>(new Set());
  const [check, setCheck] = useState<CheckResult | null>(null);
  const [filter, setFilter] = useState<Filter>("all");
  const [query, setQuery] = useState("");
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(25);
  const [fixing, setFixing] = useState<ImportRow | null>(null);
  const [attested, setAttested] = useState(false);
  const [importId] = useState(() => (crypto.randomUUID ? crypto.randomUUID() : String(Date.now())));
  const [progress, setProgress] = useState<{ done: number; total: number; nextChunk: number } | null>(null);
  const [paused, setPaused] = useState("");
  const [results, setResults] = useState<CommitItem[]>([]);
  const [summary, setSummary] = useState<CommitResult | null>(null);

  const byLine = useMemo(() => new Map((check?.rows ?? []).map((r) => [r.line, r])), [check]);
  const toImport = rows.filter((r) => !skipped.has(r.line));
  const blocking = toImport.filter((r) => byLine.get(r.line)?.status === "ERROR").length;

  async function chooseFile(file: File | undefined) {
    if (!file) return;
    setError("");
    if (!subjectReady) {
      setSubjectTouched(true);
      document.getElementById("import-subject")?.focus();
      return;
    }
    if (file.size > 2 * 1024 * 1024) {
      setError(`This file is ${(file.size / 1024 / 1024).toFixed(1)} MB. The limit is 2 MB. Save it as .xlsx or .csv with only the student columns.`);
      return;
    }
    setBusy(true);
    try {
      const form = new FormData();
      form.append("file", file);
      const res = await api.post<ReadResult>(`${BASE}/read`, form, { timeout: 2 * 60_000 });
      setRead(res.data);
      setMapping(res.data.mapping);
      setSkipped(new Set());
      if (res.data.needsMapping) setStep(2);
      else await runCheck(rowsFromRead(res.data, res.data.mapping));
    } catch (err) {
      setError(getErrorMessage(err, "We couldn't read this file. Please try again."));
    } finally {
      setBusy(false);
      if (fileInput.current) fileInput.current.value = "";
    }
  }

  async function runCheck(next: ImportRow[]) {
    if (semesterId === null) return;
    setBusy(true);
    setError("");
    try {
      const res = await api.post<CheckResult>(`${BASE}/check`,
        { semesterId, subjectCode: subjectCode.trim(), rows: next, ansi: read?.ansi ?? false });
      setRows(next);
      setCheck(res.data);
      setStep(3);
    } catch (err) {
      setError(getErrorMessage(err, "Couldn't check the rows. Please try again."));
    } finally {
      setBusy(false);
    }
  }

  function skipErrors() {
    setSkipped((s) => {
      const next = new Set(s);
      for (const r of rows) if (byLine.get(r.line)?.status === "ERROR") next.add(r.line);
      return next;
    });
  }

  function toggleSkip(line: number) {
    setSkipped((s) => {
      const next = new Set(s);
      if (next.has(line)) next.delete(line);
      else next.add(line);
      return next;
    });
  }

  async function runImport(from = 0) {
    if (semesterId === null) return;
    const parts = chunks(toImport, CHUNK);
    setPaused("");
    setProgress({ done: from * CHUNK, total: toImport.length, nextChunk: from });
    let all = from === 0 ? [] : results;
    let last: CommitResult | null = null;
    for (let i = from; i < parts.length; i++) {
      try {
        const res = await api.post<CommitResult>(`${BASE}/commit`,
          { semesterId, subjectCode: subjectCode.trim(), importId, rows: parts[i], ansi: read?.ansi ?? false, attested: true },
          { timeout: 2 * 60_000 });
        last = res.data;
        all = [...all, ...res.data.results];
        setResults(all);
        setProgress({ done: Math.min((i + 1) * CHUNK, toImport.length), total: toImport.length, nextChunk: i + 1 });
      } catch (err) {
        const done = Math.min(i * CHUNK, toImport.length);
        setPaused(axios.isAxiosError(err) && err.response?.status === 429
          ? `${getErrorMessage(err, "Too many imports.")} ${done} of ${toImport.length} imported.`
          : axios.isAxiosError(err) && !err.response
            ? `Connection lost. ${done} of ${toImport.length} imported. Nothing is lost: press Retry.`
            : `${getErrorMessage(err, "Couldn't import.")} ${done} of ${toImport.length} imported.`);
        return;
      }
    }
    const skippedHere = rows.filter((r) => skipped.has(r.line)).map<CommitItem>((r) => ({
      line: r.line, studentNumber: r.studentNumber, name: `${r.lastname}, ${r.firstname}`, result: "SKIPPED",
      studentId: null, reason: "Skipped by you.",
      course: byLine.get(r.line)?.values.course ?? r.course, subjectCode: byLine.get(r.line)?.values.subjectCode ?? r.subjectCode,
    }));
    const final = [...all, ...skippedHere].sort((a, b) => a.line - b.line);
    setResults(final);
    setSummary({
      results: final,
      created: final.filter((r) => r.result === "CREATED").length,
      skipped: final.filter((r) => r.result === "SKIPPED").length,
      failed: final.filter((r) => r.result === "FAILED").length,
      rule: last?.rule ?? "", example: last?.example ?? "2021-00123JD", expiresAt: last?.expiresAt ?? "",
    });
    setProgress(null);
    setStep(4);
  }

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    return rows.filter((r) => {
      const c = byLine.get(r.line);
      if (filter === "errors" && c?.status !== "ERROR") return false;
      if (filter === "warnings" && c?.status !== "WARNING") return false;
      if (filter === "skipped" && !skipped.has(r.line)) return false;
      return !q || `${r.studentNumber} ${r.lastname} ${r.firstname}`.toLowerCase().includes(q);
    });
  }, [rows, byLine, filter, query, skipped]);
  const pageCount = Math.max(1, Math.ceil(visible.length / pageSize));
  const current = Math.min(page, pageCount);
  const shown = visible.slice((current - 1) * pageSize, current * pageSize);

  function onDrop(e: DragEvent) {
    e.preventDefault();
    setDragging(false);
    void chooseFile(e.dataTransfer.files?.[0]);
  }

  const offline = !online && (
    <Alert className="mb-4">
      <WifiOff aria-hidden />
      <AlertDescription>You're offline. Importing needs an internet connection. Your file isn't uploaded yet.</AlertDescription>
    </Alert>
  );

  return (
    <DashboardLayout>
      <PageHeader
        title="Import students"
        description={semester ? `Into ${semester.semester}. Each student gets a temporary password and sets up their account on first sign-in.` : undefined}
        actions={
          <Link to="/coordinator/students" className={buttonVariants({ variant: "outline" })}>
            <ArrowLeft className="h-4 w-4" /> Students
          </Link>
        }
      />
      <div className="mb-4"><ImportSteps step={step} /></div>
      {offline}
      {error && (
        <Alert variant="destructive" className="mb-4"><AlertDescription>{error}</AlertDescription></Alert>
      )}

      {step === 1 && (
        <div className="flex flex-col gap-4">
          <section className="rounded-xl border p-4 text-sm">
            <h2 className="mb-2 font-semibold">How to</h2>
            <ol className="list-decimal space-y-1 pl-5 text-muted-foreground">
              <li>Download the template.</li>
              <li>Paste your class list, one student per row.</li>
              <li>Save it as .xlsx or .csv and upload it here.</li>
            </ol>
            <p className="mt-3"><span className="font-medium">Required columns:</span> Student ID, Last name, First name, Sex at birth.</p>
            <p>
              <span className="font-medium">Optional:</span> Middle name, Course (leave it blank to use your program
              code), Subject code (only if a student has a different one), Year, Email, Contact. A contact cell can have
              more than one number; separate them with /. Don't add birthdays, addresses or parents.
            </p>
            <div className="mt-3 rounded-lg bg-muted/50 p-3">
              <p className="mb-2 text-xs font-medium text-muted-foreground">Sample row</p>
              <dl className="grid grid-cols-2 gap-x-4 gap-y-1 text-xs sm:grid-cols-7">
                {[["Student ID", "2099-00123"], ["Last name", "DELA CRUZ"], ["First name", "JUAN CARLOS"], ["MI", "P."],
                  ["Sex at birth", "MALE"], ["Course", "BSIT"], ["Year", "4"]].map(([k, v]) => (
                  <div key={k}><dt className="text-muted-foreground">{k}</dt><dd className="font-medium">{v}</dd></div>
                ))}
              </dl>
            </div>
            <div className="mt-3 flex flex-wrap gap-2">
              <Button type="button" variant="outline" size="sm"
                onClick={() => downloadFile(`${BASE}/template.xlsx`, {}, "student-import-template.xlsx").catch((e: Error) => notify.error(e.message))}>
                <Download className="h-4 w-4" /> Template (.xlsx)
              </Button>
              <Button type="button" variant="outline" size="sm"
                onClick={() => downloadFile(`${BASE}/template.csv`, {}, "student-import-template.csv").catch((e: Error) => notify.error(e.message))}>
                <Download className="h-4 w-4" /> Template (.csv)
              </Button>
            </div>
          </section>
          <section className="flex flex-col gap-1.5 rounded-xl border p-4 text-sm">
            <label htmlFor="import-subject" className="font-medium">
              Subject code<span className="text-destructive" aria-hidden> *</span>
            </label>
            <Input id="import-subject" className="sm:max-w-xs" maxLength={50} autoCapitalize="characters" autoComplete="off"
              placeholder="e.g. C223-C224" value={subjectCode} required
              aria-invalid={subjectTouched && !subjectReady} aria-describedby="import-subject-help"
              onChange={(e) => setSubjectCode(e.target.value)} onBlur={() => setSubjectTouched(true)} />
            {subjectTouched && subjectProblem ? (
              <p id="import-subject-help" className="text-xs text-destructive">{subjectProblem}</p>
            ) : (
              <p id="import-subject-help" className="text-xs text-muted-foreground">
                The subject code of this class, for example C223-C224. It will be saved for every student in this file.
              </p>
            )}
          </section>
          <div
            onDragOver={(e) => { e.preventDefault(); if (subjectReady) setDragging(true); }}
            onDragLeave={() => setDragging(false)}
            onDrop={onDrop}
            className={cn("flex flex-col items-center gap-3 rounded-xl border-2 border-dashed p-6 text-center text-sm",
              dragging ? "border-primary bg-primary/5" : "border-muted-foreground/30")}
          >
            <FileSpreadsheet className="h-8 w-8 text-muted-foreground" aria-hidden />
            <p className="hidden sm:block">Drop your file here, or</p>
            <input ref={fileInput} type="file" accept=".xlsx,.csv" className="sr-only" id="import-file"
              onChange={(e) => void chooseFile(e.target.files?.[0])} />
            <Button type="button" disabled={busy || !online || semesterId === null || !subjectReady}
              onClick={() => fileInput.current?.click()}>
              <Upload className="h-4 w-4" /> {busy ? "Reading…" : "Choose file"}
            </Button>
            <p className="text-xs text-muted-foreground">
              {subjectReady ? ".xlsx or .csv, up to 2 MB and 500 students" : "Type the subject code above first."}
            </p>
          </div>
        </div>
      )}

      {step === 2 && read && (
        <section className="flex flex-col gap-4 rounded-xl border p-4">
          <div>
            <h2 className="font-semibold">Match columns</h2>
            <p className="text-sm text-muted-foreground">
              We couldn't match some columns of <span className="font-medium">{read.fileName}</span>. Pick the column for each field.
            </p>
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            {IMPORT_FIELDS.map((f) => (
              <label key={f.key} className="flex flex-col gap-1 text-sm">
                <span className="font-medium">{f.label}{f.required ? " *" : <span className="font-normal text-muted-foreground"> (optional)</span>}</span>
                <NativeSelect value={mapping[f.key] === undefined ? "" : String(mapping[f.key])}
                  onChange={(e) => setMapping((m) => ({ ...m, [f.key]: e.target.value === "" ? undefined : Number(e.target.value) }))}>
                  <NativeSelectOption value="">— Not in the file —</NativeSelectOption>
                  {read.headers.map((h, i) => (
                    <NativeSelectOption key={i} value={String(i)}>{h || `Column ${i + 1}`}</NativeSelectOption>
                  ))}
                </NativeSelect>
              </label>
            ))}
          </div>
          {missingRequired(mapping).length > 0 && (
            <p className="text-sm text-destructive">Still needed: {missingRequired(mapping).join(", ")}.</p>
          )}
          <div className="flex flex-wrap justify-end gap-2">
            <Button type="button" variant="outline" onClick={() => setStep(1)}>Back</Button>
            <Button type="button" disabled={busy || missingRequired(mapping).length > 0 || !online}
              onClick={() => void runCheck(rowsFromRead(read, mapping))}>
              {busy ? "Checking…" : "Continue"}
            </Button>
          </div>
        </section>
      )}

      {step === 3 && check && (
        <section className="flex flex-col gap-3 pb-28 sm:pb-0">
          <p className="text-sm">
            <span className="font-medium">{read?.fileName}</span> · Subject code {subjectCode.trim().toUpperCase()} · {rows.length} rows ·{" "}
            <span className="text-emerald-700 dark:text-emerald-400">{toImport.length - blocking} will be created</span> ·{" "}
            <span className="text-muted-foreground">{skipped.size} skipped</span> ·{" "}
            <span className="text-destructive">{blocking} with errors</span>
          </p>
          {read?.fileWarning && (
            <Alert><AlertDescription>{read.fileWarning}</AlertDescription></Alert>
          )}
          <div className="flex flex-wrap items-center gap-2">
            <NativeSelect aria-label="Show" value={filter} onChange={(e) => { setFilter(e.target.value as Filter); setPage(1); }}>
              <NativeSelectOption value="all">All ({rows.length})</NativeSelectOption>
              <NativeSelectOption value="errors">Errors ({check.counts.error})</NativeSelectOption>
              <NativeSelectOption value="warnings">Warnings ({check.counts.warning})</NativeSelectOption>
              <NativeSelectOption value="skipped">Skipped ({skipped.size})</NativeSelectOption>
            </NativeSelect>
            <Input className="w-full sm:w-56" placeholder="Search name or ID" value={query}
              onChange={(e) => { setQuery(e.target.value); setPage(1); }} />
            {check.counts.error > 0 && (
              <Button type="button" variant="outline" size="sm" className="sm:ml-auto" onClick={skipErrors}>Skip all rows with errors</Button>
            )}
          </div>

          <div className="hidden rounded-xl border md:block">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead className="w-12">Skip</TableHead>
                  <TableHead>Row</TableHead>
                  <TableHead>Student ID</TableHead>
                  <TableHead>Name</TableHead>
                  <TableHead>Sex at birth</TableHead>
                  <TableHead>Course</TableHead>
                  <TableHead>Subject code</TableHead>
                  <TableHead>Year</TableHead>
                  <TableHead>Status</TableHead>
                  <TableHead className="w-16" />
                </TableRow>
              </TableHeader>
              <TableBody>
                {shown.map((r) => {
                  const c = byLine.get(r.line);
                  return (
                    <TableRow key={r.line} className={cn(skipped.has(r.line) && "opacity-50")}>
                      <TableCell>
                        <input type="checkbox" className="h-4 w-4 accent-primary" aria-label={`Skip row ${r.line}`}
                          checked={skipped.has(r.line)} onChange={() => toggleSkip(r.line)} />
                      </TableCell>
                      <TableCell>{r.line}</TableCell>
                      <TableCell className="font-mono text-xs">{r.studentNumber || "—"}</TableCell>
                      <TableCell>{[r.lastname, r.firstname].filter(Boolean).join(", ") || "—"}</TableCell>
                      <TableCell>{c?.values.gender ?? "—"}</TableCell>
                      <TableCell>{c?.values.course || r.course || "—"}</TableCell>
                      <TableCell>{c?.values.subjectCode || r.subjectCode || "—"}</TableCell>
                      <TableCell>{c?.values.year ?? ""}</TableCell>
                      <TableCell className="max-w-72 whitespace-normal text-xs">{c && <StatusText row={c} />}</TableCell>
                      <TableCell>
                        {c && c.status !== "OK" && <Button type="button" size="sm" variant="ghost" onClick={() => setFixing(r)}>Fix</Button>}
                      </TableCell>
                    </TableRow>
                  );
                })}
              </TableBody>
            </Table>
          </div>

          <ul className="flex flex-col gap-2 md:hidden">
            {shown.map((r) => {
              const c: CheckedRow | undefined = byLine.get(r.line);
              return (
                <li key={r.line} className={cn("rounded-xl border p-3 text-sm", skipped.has(r.line) && "opacity-60")}>
                  <p className="text-xs text-muted-foreground">Row {r.line} · {r.studentNumber || "no ID"}</p>
                  <p className="font-medium">{[r.lastname, r.firstname].filter(Boolean).join(", ") || "—"}
                    {skipped.has(r.line) && <span className="font-normal text-muted-foreground"> (skipped)</span>}</p>
                  <p className="text-xs text-muted-foreground">{[c?.values.course || r.course, c?.values.subjectCode || r.subjectCode, c?.values.year].filter(Boolean).join(" · ")}</p>
                  {c && <div className="mt-1 text-xs"><StatusText row={c} /></div>}
                  <div className="mt-2 flex gap-2">
                    {c && c.status !== "OK" && <Button type="button" size="sm" variant="outline" onClick={() => setFixing(r)}>Fix</Button>}
                    <Button type="button" size="sm" variant="ghost" onClick={() => toggleSkip(r.line)}>
                      {skipped.has(r.line) ? "Unskip" : "Skip"}
                    </Button>
                  </div>
                </li>
              );
            })}
          </ul>
          {visible.length === 0 && <p className="py-6 text-center text-sm text-muted-foreground">No rows to show.</p>}
          <DataTablePagination page={current} pageSize={pageSize} total={visible.length} pageSizeOptions={[25, 50, 100]}
            onPageChange={setPage} onPageSizeChange={(n) => { setPageSize(n); setPage(1); }} />

          <label className="flex items-start gap-3 rounded-xl border p-3 text-sm">
            <input type="checkbox" className="mt-0.5 h-5 w-5 shrink-0 accent-primary" checked={attested}
              onChange={(e) => setAttested(e.target.checked)} />
            <span>This list comes from official school records (class list or enrollment list).</span>
          </label>

          {progress && (
            <div className="flex flex-col gap-1 text-sm" aria-live="polite">
              <Progress value={(progress.done / Math.max(1, progress.total)) * 100} />
              <span>Importing {progress.done} of {progress.total}…</span>
            </div>
          )}
          {paused && (
            <Alert variant="destructive">
              <AlertDescription className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
                <span>{paused}</span>
                <Button type="button" size="sm" disabled={!online} onClick={() => void runImport(progress?.nextChunk ?? 0)}>Retry</Button>
              </AlertDescription>
            </Alert>
          )}

          <div className="fixed inset-x-0 bottom-0 z-10 border-t bg-background/95 p-4 backdrop-blur md:static md:border-0 md:bg-transparent md:p-0">
            <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
              <Button type="button" variant="outline" disabled={Boolean(progress)} onClick={() => setStep(read?.needsMapping ? 2 : 1)}>Back</Button>
              <Button type="button" variant="outline" disabled={busy || Boolean(progress) || !online} onClick={() => void runCheck(rows)}>
                Check again
              </Button>
              <Button type="button" size="lg"
                disabled={busy || Boolean(progress) || blocking > 0 || toImport.length === 0 || !attested || !online}
                onClick={() => void runImport(0)}>
                {blocking > 0 ? `Fix or skip ${blocking} ${blocking === 1 ? "row" : "rows"}` : `Import ${toImport.length} students`}
              </Button>
            </div>
          </div>
        </section>
      )}

      {step === 4 && summary && (
        <section className="flex flex-col gap-4">
          <p className="text-base font-medium">
            {summary.created} created · {summary.skipped} skipped · {summary.failed} failed
          </p>
          {summary.failed > 0 && (
            <ul className="flex flex-col gap-1 rounded-xl border p-3 text-sm">
              {results.filter((r) => r.result === "FAILED").map((r) => (
                <li key={r.line}><span className="font-medium">Row {r.line} · {r.studentNumber}</span>: {r.reason}</li>
              ))}
            </ul>
          )}
          <Alert>
            <KeyRound aria-hidden />
            <AlertTitle>Tell your students</AlertTitle>
            <AlertDescription>
              <p>
                Their temporary password is their <span className="font-medium">Student ID + the first letter of their first name + the first
                letter of their last name</span>, in capital letters. Example: 2021-00123 + Juan + Dela Cruz = <span className="font-mono font-medium">{summary.example}</span>.
              </p>
              <p className="mt-1">It works until {summary.expiresAt}. On first sign-in they choose their own password.</p>
            </AlertDescription>
          </Alert>
          <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap">
            <Button type="button" variant="outline" onClick={() => {
              void navigator.clipboard?.writeText(classMessage(`${window.location.origin}/login`, summary.expiresAt))
                .then(() => notify.success("Message copied. Paste it in your class group chat."))
                .catch(() => notify.error("Couldn't copy. Select and copy the text yourself."));
            }}>
              <Copy className="h-4 w-4" /> Copy message for the class
            </Button>
            <Button type="button" variant="outline" onClick={() => downloadText(resultCsv(rows, results), "import-result.csv")}>
              <Download className="h-4 w-4" /> Download result (CSV)
            </Button>
            <Button type="button" onClick={() => navigate("/coordinator/students")}>Go to Students</Button>
          </div>
        </section>
      )}

      <ImportFixSheet row={fixing} checked={fixing ? byLine.get(fixing.line) : undefined} classSubjectCode={subjectCode.trim()}
        onClose={() => setFixing(null)}
        onSave={(fixed) => {
          setFixing(null);
          void runCheck(rows.map((r) => (r.line === fixed.line ? fixed : r)));
        }} />
    </DashboardLayout>
  );
}
