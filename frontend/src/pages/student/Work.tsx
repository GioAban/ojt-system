import { useCallback, useEffect, useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";
import {
  ArrowLeft, CalendarClock, CheckCircle2, Eye, FileText,
  Link2, Loader2, Lock, Plus, Trash2, Undo2, Upload, XCircle,
  CloudOff,
} from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { cn } from "@/lib/utils";
import { useFilePreview } from "@/hooks/useFilePreview";
import type { MaterialItem } from "@/types/requirements";
import { categoryLabel } from "@/lib/periodFiles";
import type { SubmissionItem, WorkDetail } from "@/types/studentProfile";
import { MaterialChip } from "@/components/requirements/MaterialChip";
import { StudentEvaluationForm, type StudentEvaluationHandle } from "@/components/evaluation/StudentEvaluationForm";
import { SIGNED_COPY_ACCEPT, isSignedCopyName } from "@/lib/evaluationForm";
import { SCOPE_LABEL, TYPE_LABEL, formatDue, formatSize, isPastDue, normType } from "@/lib/requirementUi";
import { DashboardLayout } from "@/components/DashboardLayout";
import { ConfirmDialog } from "@/components/ConfirmDialog";
import { PrivateComments } from "@/components/PrivateComments";
import { WeeklyReportEditor } from "@/components/weekly/WeeklyReportEditor";
import { DtrEditor } from "@/components/dtr/DtrEditor";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { RequiredMark } from "@/components/ui/label";
import { useOnRefresh } from "@/lib/refresh";
import { useStreamHint } from "@/lib/eventStream";
import { isOffline, useConnection } from "@/offline/connection";
import type { DraftRecord } from "@/offline/draftStore";
import { enqueue, isServerRejection, onQueueChanged, queuedFor, removeQueued, retryQueued, type QueuedFile } from "@/offline/uploadQueue";
import type { EvaluationMode } from "@/types/evaluation";
import { FeatureOffNote } from "@/components/student/FeatureOffNote";
import { ALL_FEATURES_ON, type StudentFeatures } from "@/lib/studentFeatures";
import { ARCHIVED_TOOLTIP } from "@/lib/archivedSemester";
import { useSemesterReadOnly } from "@/hooks/useSemesterReadOnly";
import {
  UNSUBMIT_TITLE,
  UNSUBMITTED_TOAST,
  checkedNote,
  historyTime,
  turnInDescription,
  turnedInNote,
  unsubmitButton,
  unsubmitDescription,
} from "@/lib/unsubmit";

const MAX_BYTES = 25 * 1024 * 1024;

function statusChip(status: string) {
  switch (status.trim().toLowerCase()) {
    case "checked":
      return { text: "Checked", cls: "border-emerald-600/30 bg-emerald-600/10 text-emerald-700 dark:text-emerald-400" };
    case "for checking":
      return { text: "Turned in", cls: "border-blue-600/30 bg-blue-600/10 text-blue-700 dark:text-blue-400" };
    case "invalid":
      return { text: "Needs revision", cls: "border-red-500/30 bg-red-500/10 text-red-600 dark:text-red-400" };
    default:
      return { text: "Assigned", cls: "border-border bg-muted text-muted-foreground" };
  }
}

function ItemRow({
  item, removable, busy, onRemove, onOpen,
}: { item: SubmissionItem; removable: boolean; busy: boolean; onRemove: () => void; onOpen: () => void }) {
  const isLink = item.kind === "LINK";
  const Icon = isLink ? Link2 : FileText;
  return (
    <li className="flex items-center gap-3 rounded-lg border bg-background p-2.5">
      <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-md bg-muted text-muted-foreground">
        <Icon className="h-5 w-5" />
      </div>
      <div className="min-w-0 flex-1">
        {/* Bukas sa page (preview); ang link ay sa bagong tab */}
        <button type="button" onClick={onOpen} className="block max-w-full truncate text-left text-sm font-medium hover:underline focus-visible:underline focus-visible:outline-none">
          {item.name}
        </button>
        <p className="truncate text-xs text-muted-foreground">
          {isLink ? item.url : formatSize(item.sizeBytes) || "File"}
        </p>
      </div>
      {removable && (
        <Button
          type="button" variant="ghost" size="icon" disabled={busy}
          aria-label={`Remove ${item.name}`} onClick={onRemove}
        >
          <Trash2 className="h-4 w-4" />
        </Button>
      )}
    </li>
  );
}

export default function WorkPage() {
  const { scope, id } = useParams();
  const base = `/student/work/${scope}/${id}`;
  // Batch 24: naka-archive ang semester = tingin at download lang
  const { readOnly } = useSemesterReadOnly();
  // Bukas sa page ang mga file (FilePreview), hindi download
  const preview = useFilePreview();
  const [data, setData] = useState<WorkDetail | null>(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [dragging, setDragging] = useState(false);
  const [linkOpen, setLinkOpen] = useState(false);
  const [linkUrl, setLinkUrl] = useState("");
  const [linkName, setLinkName] = useState("");
  const [hours, setHours] = useState("");
  const [confirmTurnIn, setConfirmTurnIn] = useState(false);
  const [confirmUnsubmit, setConfirmUnsubmit] = useState(false);
  const fileRef = useRef<HTMLInputElement>(null);
  const evaluationRef = useRef<StudentEvaluationHandle>(null);
  const [scores, setScores] = useState<{ missing: string[]; any: boolean; mode?: EvaluationMode }>({ missing: [], any: false });
  // Mga file na naghihintay ma-upload (offline): nasa device hanggang matanggap ng server
  const [queued, setQueued] = useState<DraftRecord<QueuedFile>[]>([]);
  // Mga online editor na pinatay ng coordinator sa Settings. null = kinukuha pa (huwag munang ipakita ang editor).
  // Naka-cache ang sagot (offline: ang huling nakuha); kapag wala talaga, gaya ng dati (naka-on lahat).
  const [features, setFeatures] = useState<StudentFeatures | null>(null);
  const { online } = useConnection();

  const load = useCallback(() => {
    api
      .get<WorkDetail>(base)
      .then((res) => {
        setData(res.data);
        setHours(res.data.hours === null ? "" : String(res.data.hours));
        setError("");
      })
      .catch((err) => setError(getErrorMessage(err, "Couldn't open this requirement.")));
  }, [base]);

  useEffect(() => { load(); }, [load]);
  // Refresh o binago ng coordinator habang nakabukas: kunin ulit, pero huwag galawin ang tinatype na hours
  const reloadQuiet = useCallback(() => {
    api
      .get<WorkDetail>(base)
      .then((res) => setData(res.data))
      .catch(() => {
        // mananatili ang nakikita
      });
  }, [base]);
  useOnRefresh(reloadQuiet);
  useStreamHint(reloadQuiet);

  const loadFeatures = useCallback(() => {
    api
      .get<StudentFeatures>("/student/features")
      .then((res) => setFeatures({ ...ALL_FEATURES_ON, ...res.data }))
      .catch(() => setFeatures((cur) => cur ?? ALL_FEATURES_ON));
  }, []);
  // Kinukuha ulit pagbalik ng koneksyon (baka binago ng coordinator habang offline)
  useEffect(() => { loadFeatures(); }, [loadFeatures, online]);
  useOnRefresh(loadFeatures);
  useStreamHint(loadFeatures);

  useEffect(() => {
    if (!scope || !id) return;
    let cancelled = false;
    let before = -1;
    const read = () => {
      void queuedFor(scope, id).then((items) => {
        if (cancelled) return;
        // May na-upload na: kunin ulit ang listahan ng attachments
        if (before >= 0 && items.length < before) reloadQuiet();
        before = items.length;
        setQueued(items);
      });
    };
    read();
    const stop = onQueueChanged(read);
    return () => {
      cancelled = true;
      stop();
    };
  }, [scope, id, reloadQuiet]);

  async function run<T>(action: () => Promise<T>, okMsg?: string) {
    setBusy(true);
    try {
      await action();
      if (okMsg) notify.success(okMsg);
    } catch (err) {
      notify.error(getErrorMessage(err, "Something went wrong. Please try again."));
      load();
    } finally {
      setBusy(false);
    }
  }

  async function upload(files: FileList | File[]) {
    if (!data?.canEdit) return;
    for (const file of Array.from(files)) {
      if (file.size > MAX_BYTES) {
        notify.error(`${file.name} is too big. The limit is 25 MB.`);
        continue;
      }
      if (data.systemKey && !isSignedCopyName(file.name)) {
        notify.error(`${file.name} isn't an image or PDF. Upload the signed copy as an image or PDF.`);
        continue;
      }
      // Offline: itabi sa device, i-upload pagbalik ng koneksyon
      if (isOffline()) {
        await keepOffline(file);
        continue;
      }
      const form = new FormData();
      form.append("file", file);
      setBusy(true);
      try {
        const res = await api.post<WorkDetail>(`${base}/files`, form);
        setData(res.data);
      } catch (err) {
        // Naputol ang koneksyon (walang sagot ang server): itabi; kung tinanggihan ng server, sabihin kung bakit
        if (isServerRejection(err)) {
          notify.error(getErrorMessage(err, "Something went wrong. Please try again."));
          load();
        } else {
          await keepOffline(file);
        }
      } finally {
        setBusy(false);
      }
    }
  }

  async function keepOffline(file: File) {
    if (!scope || !id) return;
    const problem = await enqueue(scope, id, data?.title ?? "Your work", file);
    if (problem) notify.error(problem);
    else notify.success(`${file.name} is saved on this device. It will upload when you're back online.`);
  }

  async function addLink() {
    await run(async () => {
      const res = await api.post<WorkDetail>(`${base}/links`, {
        url: linkUrl.trim(), name: linkName.trim() || null,
      });
      setData(res.data);
      setLinkOpen(false);
      setLinkUrl("");
      setLinkName("");
    }, "Link added.");
  }

  async function remove(item: SubmissionItem) {
    await run(async () => {
      const res = await api.delete<WorkDetail>(`${base}/items/${item.id}`);
      setData(res.data);
    });
  }

  async function turnIn() {
    setConfirmTurnIn(false);
    await run(async () => {
      // Ang huling tinype na score ang dapat masuri at maisumite
      await evaluationRef.current?.flush();
      const res = await api.post<WorkDetail>(`${base}/turn-in`, {
        hours: data?.needsHours ? Number(hours) : null,
      });
      setData(res.data);
    }, "Turned in! Your coordinator will check it.");
  }

  async function unsubmit() {
    setConfirmUnsubmit(false);
    await run(async () => {
      const res = await api.post<WorkDetail>(`${base}/unsubmit`);
      setData(res.data);
    }, UNSUBMITTED_TOAST);
  }

  function openMaterial(material: MaterialItem) {
    // Bukas sa page; ang link ay sa bagong tab
    const files = data?.materials ?? [];
    preview.show(files.map((m) => ({
      name: m.name,
      path: m.kind === "LINK" ? undefined : `${base}/materials/${m.id}/file`,
      url: m.kind === "LINK" ? m.url : null,
      size: m.size,
      contentType: m.contentType,
    })), files.indexOf(material));
  }

  const previewItems = (data?.items ?? []).map((it) => ({
    name: it.name,
    path: it.kind === "FILE" ? `${base}/items/${it.id}/file` : undefined,
    url: it.kind === "LINK" ? it.url : null,
    size: it.sizeBytes,
  }));

  const hoursValid = hours.trim() !== "" && Number(hours) >= 0 && Number(hours) <= 744 && Number.isFinite(Number(hours));
  const chip = data ? statusChip(data.status) : null;
  const checked = data?.status.trim().toLowerCase() === "checked";
  const turnedIn = data?.status.trim().toLowerCase() === "for checking";
  const invalid = data?.status.trim().toLowerCase() === "invalid";
  const unsubmitUi = unsubmitButton(data ?? { canUnsubmit: false });
  // Signed copy lang: walang score na kailangan. Encode: lahat. Dati: lahat o wala.
  const encoding = features?.evalEncoding ?? true;
  const scoresIncomplete = Boolean(data?.systemKey) && encoding && scores.mode !== "SIGNED_COPY"
    && (scores.mode === "ENCODE" || scores.any) && scores.missing.length > 0;
  const overdue = data ? isPastDue(data.dueDate) && !checked && !turnedIn && !data.closed : false;

  return (
    <DashboardLayout>
      <Link to="/student/home" className="mb-4 inline-flex items-center gap-1 py-1 text-sm text-muted-foreground hover:text-foreground pointer-coarse:py-2.5">
        <ArrowLeft className="h-4 w-4" /> Back to Home
      </Link>

      {error && !data && <p className="text-sm text-destructive">{error}</p>}

      {!data && !error && (
        <div className="grid gap-6 lg:grid-cols-[1fr_340px]">
          <Skeleton className="h-64 w-full rounded-xl" />
          <Skeleton className="h-64 w-full rounded-xl" />
        </div>
      )}

      {data?.locked && (
        <div className="flex flex-col items-center gap-3 rounded-xl border border-dashed py-14 text-center">
          <Lock className="h-8 w-8 text-muted-foreground" />
          <h1 className="px-4 text-lg font-semibold">{data.title}</h1>
          <p className="max-w-sm px-4 text-sm text-muted-foreground">
            Not open yet. Your coordinator will open this when it is time.
          </p>
        </div>
      )}

      {data && !data.locked && chip && (
        <div className="grid items-start gap-6 lg:grid-cols-[1fr_340px]">
          {/* Kaliwa: ang requirement mismo */}
          <section className="min-w-0 rounded-xl border bg-card p-4 sm:p-5">
            <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">
              {data.systemKey ? data.title : (SCOPE_LABEL[data.scope] ?? "Requirement")} · {TYPE_LABEL[normType(data.type)]}
            </p>
            <h1 className="mt-1 break-words text-xl font-bold tracking-tight sm:text-2xl">{data.title}</h1>
            <p
              className={cn(
                "mt-2 inline-flex items-center gap-1.5 text-sm",
                overdue ? "font-medium text-red-600 dark:text-red-400" : "text-muted-foreground",
              )}
            >
              <CalendarClock className="h-4 w-4" />
              {data.dueDate ? `Due ${formatDue(data.dueDate, true)}` : "No due date"}
              {overdue && " · Overdue"}
            </p>

            <h2 className="mb-1 mt-6 text-sm font-semibold">Instructions</h2>
            {data.instructions && data.instructions.trim() ? (
              <p className="whitespace-pre-wrap text-sm leading-relaxed text-foreground/90">{data.instructions}</p>
            ) : (
              <p className="text-sm text-muted-foreground">No instructions were added.</p>
            )}

            {data.templateName && (
              <>
                <h2 className="mb-2 mt-6 text-sm font-semibold">Template</h2>
                <button
                  type="button"
                  onClick={() => preview.show([{ name: data.templateName ?? "Template", path: `${base}/template/file` }])}
                  className="flex w-full items-center gap-3 rounded-lg border bg-background p-2.5 text-left transition hover:bg-muted/50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                >
                  <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-md bg-primary/10 text-primary">
                    <FileText className="h-5 w-5" />
                  </div>
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-sm font-medium">{data.templateName}</p>
                    <p className="text-xs text-muted-foreground">View it, then Download, fill it out and upload it on the right</p>
                  </div>
                  <Eye className="h-4 w-4 text-muted-foreground" />
                </button>
              </>
            )}

            {data.materials.length > 0 && (
              <>
                {/* Batch 31: sa weekly report at DTR, ang mga file ng coordinator para sa period */}
                <h2 className="mb-2 mt-6 text-sm font-semibold">
                  {data.scope === "requirement" ? "Attachments" : "Files from your coordinator"}
                </h2>
                <div className="grid gap-2 sm:grid-cols-2">
                  {data.materials.map((m) => (
                    <MaterialChip
                      key={m.id}
                      kind={m.kind}
                      name={m.name}
                      url={m.url}
                      size={m.size}
                      contentType={m.contentType}
                      title={m.title}
                      kindLabel={m.category ? categoryLabel(m.category) : undefined}
                      onOpen={() => openMaterial(m)}
                    />
                  ))}
                </div>
              </>
            )}

            {data.systemKey && features && !features.evalEncoding && (
              <div className="mt-6 border-t pt-5">
                <FeatureOffNote feature="eval" />
              </div>
            )}

            {data.systemKey && features?.evalEncoding && (
              <div className="mt-6 border-t pt-5">
                <StudentEvaluationForm
                  key={`${data.status}-${data.closed}`}
                  ref={evaluationRef}
                  requirementId={data.id}
                  canEdit={data.canEdit}
                  onScoresChange={setScores}
                />
              </div>
            )}

            {data.scope === "weekly" && id && features && (
              <div className="mt-6 border-t pt-5">
                {features.weeklyEditor ? <WeeklyReportEditor refId={id} /> : <FeatureOffNote feature="weekly" />}
              </div>
            )}

            {data.scope === "dtr" && id && features && !features.dtrMaker && (
              <div className="mt-6 border-t pt-5">
                <FeatureOffNote feature="dtr" />
              </div>
            )}

            {data.scope === "dtr" && id && features?.dtrMaker && (
              <div className="mt-6 border-t pt-5">
                <DtrEditor
                  refId={id}
                  onHoursChange={(h) => { if (data.canEdit && h > 0) setHours(String(h)); }}
                />
              </div>
            )}
          </section>

          {/* Kanan: ang gawa ng student */}
          <aside className="min-w-0 rounded-xl border bg-card p-4 sm:p-5 lg:sticky lg:top-18">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">{data.systemKey ? "Signed copy" : "Your work"}</h2>
              <span className={cn("rounded-full border px-2.5 py-0.5 text-xs font-medium", chip.cls)}>{chip.text}</span>
            </div>

            {data.closed && (
              <div className="mt-3 flex items-start gap-2 rounded-lg border bg-muted/50 p-3 text-sm text-muted-foreground">
                <Lock className="mt-0.5 h-4 w-4 shrink-0" />
                <p>Your coordinator closed this evaluation. Your work is saved, but you can't change it until it's reopened.</p>
              </div>
            )}
            {checked && (
              <div className="mt-3 flex items-start gap-2 rounded-lg border border-emerald-600/30 bg-emerald-600/10 p-3 text-sm text-emerald-800 dark:text-emerald-300">
                <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0" />
                <p>{checkedNote(data.canUnsubmit)}</p>
              </div>
            )}
            {invalid && !data.closed && (
              <div className="mt-3 flex items-start gap-2 rounded-lg border border-red-500/30 bg-red-500/10 p-3 text-sm text-red-700 dark:text-red-300">
                <XCircle className="mt-0.5 h-4 w-4 shrink-0" />
                <p>Your coordinator marked this as invalid. Please fix your work and turn it in again.</p>
              </div>
            )}
            {turnedIn && !data.closed && (
              <div className="mt-3 flex items-start gap-2 rounded-lg border bg-muted/50 p-3 text-sm text-muted-foreground">
                <Lock className="mt-0.5 h-4 w-4 shrink-0" />
                <p>{turnedInNote(data.canUnsubmit)}</p>
              </div>
            )}

            {data.items.length > 0 && (
              <ul className="mt-4 flex flex-col gap-2">
                {data.items.map((it) => (
                  <ItemRow key={it.id} item={it} removable={data.canEdit} busy={busy} onRemove={() => void remove(it)}
                    onOpen={() => preview.show(previewItems, data.items.indexOf(it), { title: data.title })} />
                ))}
              </ul>
            )}

            {queued.length > 0 && (
              <ul className="mt-3 flex flex-col gap-2" aria-label="Waiting to upload">
                {queued.map((q) => (
                  <li key={q.key} className="flex flex-wrap items-center gap-2 rounded-lg border border-dashed p-3 text-sm">
                    <CloudOff className="h-4 w-4 shrink-0 text-muted-foreground" />
                    <span className="min-w-0 flex-1 truncate font-medium" title={q.data.name}>{q.data.name}</span>
                    <span className={cn("w-full text-xs sm:w-auto", q.error ? "text-destructive" : "text-muted-foreground")}>
                      {q.error ? `Not uploaded: ${q.error}` : "Waiting to upload (saved on this device)"}
                    </span>
                    {q.error && (
                      <Button type="button" variant="outline" size="sm" onClick={() => void retryQueued(q)}>Retry</Button>
                    )}
                    <Button type="button" variant="ghost" size="sm" className="text-destructive hover:text-destructive"
                      onClick={() => void removeQueued(q)}>
                      Remove
                    </Button>
                  </li>
                ))}
              </ul>
            )}

            {data.canEdit && (
              <div
                onDragOver={(e) => { e.preventDefault(); setDragging(true); }}
                onDragLeave={() => setDragging(false)}
                onDrop={(e) => {
                  e.preventDefault();
                  setDragging(false);
                  if (e.dataTransfer.files.length) void upload(e.dataTransfer.files);
                }}
                className={cn(
                  "mt-4 flex flex-col items-center gap-2 rounded-lg border-2 border-dashed p-5 text-center transition",
                  dragging ? "border-primary bg-primary/5" : "border-border",
                )}
              >
                {busy ? <Loader2 className="h-5 w-5 animate-spin text-muted-foreground" /> : <Upload className="h-5 w-5 text-muted-foreground" />}
                <p className="text-sm text-muted-foreground">Drag a file here, or</p>
                <div className="flex flex-wrap justify-center gap-2">
                  <Button type="button" variant="outline" size="sm" disabled={busy || readOnly} title={readOnly ? ARCHIVED_TOOLTIP : undefined} onClick={() => fileRef.current?.click()}>
                    <Plus className="mr-1 h-4 w-4" /> Upload file
                  </Button>
                  {!data.systemKey && (
                    <Button type="button" variant="outline" size="sm" disabled={busy || readOnly} title={readOnly ? ARCHIVED_TOOLTIP : undefined} onClick={() => setLinkOpen(true)}>
                      <Link2 className="mr-1 h-4 w-4" /> Add link
                    </Button>
                  )}
                </div>
                <p className="text-xs text-muted-foreground">
                  {data.systemKey ? "An image or PDF, up to 25 MB" : "Up to 25 MB per file"}
                </p>
                <input
                  ref={fileRef} type="file" multiple className="hidden"
                  accept={data.systemKey ? SIGNED_COPY_ACCEPT : undefined}
                  onChange={(e) => {
                    if (e.target.files?.length) void upload(e.target.files);
                    e.target.value = "";
                  }}
                />
              </div>
            )}

            {data.needsHours && (
              <div className="mt-4">
                <label htmlFor="work-hours" className="text-sm font-medium">Hours rendered this month<RequiredMark /></label>
                <Input
                  id="work-hours" type="number" inputMode="decimal" min={0} max={744} step="0.5"
                  disabled={!data.canEdit} value={hours} onChange={(e) => setHours(e.target.value)}
                  placeholder="e.g. 120"
                  className="mt-1.5"
                />
                {data.canEdit && hours.trim() !== "" && !hoursValid && (
                  <p className="mt-1 text-xs text-destructive">Enter a number from 0 to 744.</p>
                )}
              </div>
            )}

            {data.canEdit && (
              <Button className="mt-4 w-full" title={readOnly ? ARCHIVED_TOOLTIP : undefined} disabled={readOnly || busy || !data.canTurnIn || scoresIncomplete || queued.length > 0 || (data.needsHours && !hoursValid)} onClick={() => setConfirmTurnIn(true)}>
                Turn in
              </Button>
            )}
            {data.canEdit && queued.length > 0 && (
              <p className="mt-2 text-center text-xs text-muted-foreground">
                Wait until your files finish uploading before turning in.
              </p>
            )}
            {data.canEdit && !data.canTurnIn && (
              <p className="mt-2 text-center text-xs text-muted-foreground">
                {data.systemKey ? "Upload the signed copy (an image or PDF) to turn in." : "Add a file or a link to turn in."}
              </p>
            )}
            {data.canEdit && scoresIncomplete && (
              <p role="alert" className="mt-2 text-xs text-destructive">
                Fill in all the scores to turn in. Missing: {scores.missing.join(", ")}.
              </p>
            )}
            {/* Batch 30: puwede ring bawiin ang Checked; naka-disable na may dahilan kapag naka-off sa coordinator */}
            {unsubmitUi.show && (
              <>
                <Button
                  className="mt-4 w-full"
                  variant="outline"
                  disabled={busy || readOnly || unsubmitUi.disabled}
                  aria-describedby={unsubmitUi.reason ? "unsubmit-reason" : undefined}
                  title={readOnly ? ARCHIVED_TOOLTIP : undefined}
                  onClick={() => setConfirmUnsubmit(true)}
                >
                  <Undo2 className="mr-1 h-4 w-4" /> Unsubmit
                </Button>
                {unsubmitUi.reason && (
                  <p id="unsubmit-reason" className="mt-2 text-center text-xs text-muted-foreground">
                    {unsubmitUi.reason}
                  </p>
                )}
              </>
            )}
            {checked && data.items.length === 0 && (
              <p className="mt-3 text-sm text-muted-foreground">Nothing was attached.</p>
            )}

            {(data.history?.length ?? 0) > 0 && (
              <div className="mt-6 border-t pt-4">
                <h3 className="text-sm font-medium">History</h3>
                <ul className="mt-2 flex flex-col gap-1 text-xs text-muted-foreground" aria-label="History">
                  {data.history!.map((h, i) => (
                    <li key={i} className={cn(h.wasChecked && "text-amber-700 dark:text-amber-400")}>
                      {h.label}
                      {h.at && <span> · {historyTime(h.at)}</span>}
                    </li>
                  ))}
                </ul>
              </div>
            )}

            <div className="mt-6 border-t pt-4">
              <PrivateComments
                listUrl={`${base}/comments`}
                postUrl={`${base}/comments`}
                otherParty="your coordinator"
                readOnly={!data.canComment}
              />
            </div>
          </aside>
        </div>
      )}

      <Dialog open={linkOpen} onOpenChange={(o) => { if (!busy) setLinkOpen(o); }}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Add link</DialogTitle>
            <DialogDescription>Paste a link to your work, like a Google Drive or Docs link. Make sure your coordinator can open it.</DialogDescription>
          </DialogHeader>
          <div className="flex flex-col gap-3">
            <Input autoFocus placeholder="https://..." value={linkUrl} onChange={(e) => setLinkUrl(e.target.value)} />
            <Input placeholder="Name (optional)" value={linkName} onChange={(e) => setLinkName(e.target.value)} />
          </div>
          <DialogFooter>
            <Button variant="outline" disabled={busy} onClick={() => setLinkOpen(false)}>Cancel</Button>
            <Button disabled={busy || !/^https?:\/\/.+/i.test(linkUrl.trim())} onClick={() => void addLink()}>
              {busy ? "Adding…" : "Add link"}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <ConfirmDialog
        open={confirmTurnIn}
        title="Turn in your work?"
        description={turnInDescription(features?.unsubmit ?? true)}
        confirmLabel="Turn in"
        loading={busy}
        onConfirm={() => void turnIn()}
        onCancel={() => setConfirmTurnIn(false)}
      />
      <ConfirmDialog
        open={confirmUnsubmit}
        title={UNSUBMIT_TITLE}
        description={unsubmitDescription(checked, !!data?.needsHours)}
        confirmLabel="Unsubmit"
        loading={busy}
        onConfirm={() => void unsubmit()}
        onCancel={() => setConfirmUnsubmit(false)}
      />
      {preview.element}
    </DashboardLayout>
  );
}
