import { useCallback, useEffect, useImperativeHandle, useRef, useState, type Ref } from "react";
import { CheckCircle2, CloudOff, Loader2, PencilLine, TriangleAlert } from "lucide-react";
import axios from "axios";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { useOnRefresh } from "@/lib/refresh";
import { formatLongDate } from "@/lib/dates";
import { hasAnyScore, missingScores, toUpdate } from "@/lib/evaluationForm";
import type { EvaluationFormData, EvaluationMode } from "@/types/evaluation";
import { EvaluationForm } from "@/components/evaluation/EvaluationForm";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { FEATURE_DBS, createDraftStore } from "@/offline/draftStore";
import { refreshSyncSummary } from "@/offline/syncSummary";

const AUTOSAVE_MS = 1000;

/** Kopya ng tinatype sa device (IndexedDB), para hindi mawala kahit offline o i-reload ang page */
const drafts = createDraftStore<EvaluationFormData>(FEATURE_DBS.evaluation);

/** Ang draft sa device sa ibabaw ng galing sa server: mga score ng parehong criteria, at ang mga teksto */
function mergeDraft(server: EvaluationFormData, local: EvaluationFormData): EvaluationFormData {
  const scores = new Map(local.criteria.map((c) => [c.id, c.score]));
  return {
    ...server,
    criteria: server.criteria.map((c) => (scores.has(c.id) ? { ...c, score: scores.get(c.id) ?? null } : c)),
    strongPoints: local.strongPoints,
    needsImprovement: local.needsImprovement,
    discussed: local.discussed,
    supervisorName: local.supervisorName,
    supervisorPosition: local.supervisorPosition,
    date: local.date,
    periodFrom: local.periodFrom,
    periodTo: local.periodTo,
    contactNo: local.contactNo,
  };
}

export interface StudentEvaluationHandle {
  /** Sine-save agad ang nakabinbin; nagba-bato ng error kapag pumalya */
  flush: () => Promise<void>;
}

interface Props {
  requirementId: number;
  canEdit: boolean;
  onScoresChange: (scores: { missing: string[]; any: boolean; mode?: EvaluationMode }) => void;
  ref?: Ref<StudentEvaluationHandle>;
}

/** Form ng student: kusang nase-save bilang draft sa server */
export function StudentEvaluationForm({ requirementId, canEdit, onScoresChange, ref }: Props) {
  const url = `/student/evaluations/${requirementId}`;
  const [form, setForm] = useState<EvaluationFormData | null>(null);
  const [loadError, setLoadError] = useState("");
  const [reloadToken, setReloadToken] = useState(0);
  const [saveState, setSaveState] = useState<"idle" | "saving" | "saved" | "error" | "offline">("idle");
  const [saveError, setSaveError] = useState("");

  const latest = useRef<EvaluationFormData | null>(null);
  const dirty = useRef(false);
  const timer = useRef<number | null>(null);
  const inFlight = useRef<Promise<void> | null>(null);
  /** Tinanggihan ng server (hal. 400): huwag ulitin nang kusa hanggang may bagong tinype */
  const rejected = useRef(false);

  const draftKey = `evaluation:${requirementId}`;

  useEffect(() => {
    let cancelled = false;
    void (async () => {
      const local = await drafts.load(draftKey);
      try {
        const res = await api.get<EvaluationFormData>(url);
        if (cancelled) return;
        // May hindi pa naipadala sa device: iyon ang ipapakita at ipapadala (kung puwede pang baguhin)
        if (local?.dirty && res.data.editable && canEdit) {
          const merged = mergeDraft(res.data, local.data);
          latest.current = merged;
          dirty.current = true;
          setForm(merged);
          // Ipapadala ng retry sa ibaba (agad pagkakonekta, o sa loob ng ilang segundo)
          setSaveState("idle");
        } else {
          latest.current = res.data;
          setForm(res.data);
        }
        setLoadError("");
      } catch (err) {
        if (cancelled) return;
        // Offline: ang kopya sa device, kung mayroon
        if (local) {
          latest.current = local.data;
          dirty.current = local.dirty;
          setForm(local.data);
          setSaveState(local.dirty ? "offline" : "idle");
          setLoadError("");
        } else {
          setLoadError(getErrorMessage(err, "Couldn't load the evaluation form."));
        }
      }
    })();
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [url, reloadToken]);

  useEffect(() => {
    if (form) onScoresChange({ missing: missingScores(form), any: hasAnyScore(form), mode: form.mode ?? null });
  }, [form, onScoresChange]);

  // Iisang save lang ang tumatakbo, at laging ang pinakahuling laman ang ipinapadala
  const persist = useCallback(async (): Promise<void> => {
    if (timer.current !== null) {
      window.clearTimeout(timer.current);
      timer.current = null;
    }
    if (inFlight.current) await inFlight.current.catch(() => undefined);

    while (dirty.current && latest.current) {
      dirty.current = false;
      setSaveState("saving");
      const request = api
        .put(url, toUpdate(latest.current))
        .then(() => {
          setSaveState("saved");
          // Naipadala na: hindi na kailangan ang kopya sa device (maliban kung may bagong tinype)
          if (!dirty.current) void drafts.remove(draftKey).then(() => refreshSyncSummary());
          setSaveError("");
        })
        .catch((err) => {
          dirty.current = true;
          // Walang koneksyon: naghihintay; tinanggihan ng server: may dahilan (nasa device pa rin ang kopya)
          const offline = axios.isAxiosError(err) && !err.response;
          rejected.current = !offline;
          setSaveState(offline ? "offline" : "error");
          setSaveError(getErrorMessage(err, "Couldn't save your scores."));
          throw err;
        })
        .finally(() => {
          inFlight.current = null;
        });
      inFlight.current = request;
      await request;
    }
  }, [url]);

  useImperativeHandle(ref, () => ({ flush: persist }), [persist]);

  // Hindi pa naipapadala (offline, o galing sa device pagbukas): subukan pagbalik ng koneksyon at paminsan-minsan
  useEffect(() => {
    const tryPush = () => {
      if (dirty.current && !rejected.current && navigator.onLine && timer.current === null && !inFlight.current) {
        void persist().catch(() => undefined);
      }
    };
    window.addEventListener("online", tryPush);
    const id = window.setInterval(tryPush, 5000);
    return () => {
      window.removeEventListener("online", tryPush);
      window.clearInterval(id);
    };
  }, [persist]);

  // Refresh sa top nav: kunin ulit lang kapag walang hindi pa na-save (hindi mabubura ang tinatype)
  useOnRefresh(() => {
    if (dirty.current || timer.current !== null || inFlight.current) return;
    api
      .get<EvaluationFormData>(url)
      .then((res) => {
        if (dirty.current) return; // nag-type habang kinukuha
        latest.current = res.data;
        setForm(res.data);
      })
      .catch(() => {
        // mananatili ang nakikita
      });
  });

  // Huwag mawala ang huling tinype kapag umalis sa pahina
  useEffect(
    () => () => {
      if (dirty.current) void persist().catch(() => undefined);
    },
    [persist],
  );

  function change(next: EvaluationFormData) {
    latest.current = next;
    dirty.current = true;
    rejected.current = false;
    setForm(next);
    setSaveState("idle");
    void drafts
      .save({
        key: draftKey,
        label: "Evaluation scores",
        detail: next.key === "MIDTERM_EVALUATION" ? "Midterm evaluation" : "Final evaluation",
        link: `/student/work/requirement/${requirementId}`,
        dirty: true,
        clientUpdatedAt: Date.now(),
        data: next,
      })
      .then(() => refreshSyncSummary());
    if (timer.current !== null) window.clearTimeout(timer.current);
    timer.current = window.setTimeout(() => {
      void persist().catch(() => undefined);
    }, AUTOSAVE_MS);
  }

  if (loadError && !form) {
    return (
      <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-destructive/30 p-3 text-sm text-destructive">
        {loadError}
        <Button type="button" variant="outline" size="sm" onClick={() => setReloadToken((t) => t + 1)}>
          Retry
        </Button>
      </div>
    );
  }
  if (!form) return <Skeleton className="h-96 w-full" />;

  return (
    <div className="flex flex-col gap-3">
      <div className="flex min-h-5 flex-wrap items-center justify-end gap-x-4 gap-y-1 text-xs text-muted-foreground" aria-live="polite">
        {form.editedBy && (
          <span className="mr-auto inline-flex items-center gap-1">
            <PencilLine className="h-3 w-3" />
            Edited by coordinator{form.editedAt ? ` · ${formatLongDate(form.editedAt)}` : ""}
          </span>
        )}
        {saveState === "saving" && (
          <span className="inline-flex items-center gap-1">
            <Loader2 className="h-3 w-3 animate-spin" /> Saving…
          </span>
        )}
        {saveState === "offline" && (
          <span className="inline-flex items-center gap-1">
            <CloudOff className="h-3 w-3" /> Saved on this device. Waiting for a connection…
          </span>
        )}
        {saveState === "saved" && (
          <span className="inline-flex items-center gap-1">
            <CheckCircle2 className="h-3 w-3" /> Saved
          </span>
        )}
        {saveState === "error" && (
          <span className="inline-flex items-center gap-2 text-destructive">
            <TriangleAlert className="h-3 w-3" /> {saveError}
            <Button type="button" variant="outline" size="sm" onClick={() => void persist().catch(() => undefined)}>
              Retry
            </Button>
          </span>
        )}
      </div>
      {form.mode === "SIGNED_COPY" ? (
        <>
          <p role="status" className="rounded-lg border bg-muted/40 p-3 text-sm">
            Just upload the signed copy. Your coordinator will encode the scores from it.
          </p>
          {/* Na-encode na ng coordinator: makikita ng student, hindi mababago */}
          {hasAnyScore(form) && <EvaluationForm value={form} onChange={change} readOnly />}
        </>
      ) : (
        <>
          {form.mode === "ENCODE" && canEdit && (
            <p role="status" className="rounded-lg border bg-muted/40 p-3 text-sm">
              Fill in all the scores and upload the signed copy before turning in.
            </p>
          )}
          <EvaluationForm value={form} onChange={change} readOnly={!canEdit} />
        </>
      )}
    </div>
  );
}
