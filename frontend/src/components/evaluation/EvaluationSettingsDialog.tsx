import { useEffect, useState } from "react";
import { TriangleAlert } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { cn } from "@/lib/utils";
import type { EvaluationMode } from "@/types/evaluation";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Skeleton } from "@/components/ui/skeleton";
import { CriteriaEditor } from "@/components/evaluation/CriteriaEditor";
import { weightTotal, type CriterionDraft } from "@/lib/criteriaDraft";

type EvaluationKey = "MIDTERM_EVALUATION" | "FINAL_EVALUATION";

interface CriterionRow {
  id: number;
  category: string | null;
  name: string;
  weight: number | null;
  maxScore: number;
  scored: boolean;
}

interface Settings {
  key: EvaluationKey;
  mode: EvaluationMode;
  defaultMax: number;
  started: number;
  criteria: CriterionRow[];
}

interface Props {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  semesterId: number;
  evaluationKey: EvaluationKey;
  title: string;
}

const MODES: { value: EvaluationMode; label: string; preview: string }[] = [
  {
    value: null,
    label: "Signed copy; scores are optional",
    preview: "The student uploads the signed copy and may fill in the scores (all or none). This is how it works today.",
  },
  {
    value: "SIGNED_COPY",
    label: "Signed copy only",
    preview: "The student only uploads the signed copy. You can encode the scores from it when you check it.",
  },
  {
    value: "ENCODE",
    label: "Student encodes the scores",
    preview: "The student must fill in every score and upload the signed copy before turning in.",
  },
];

function toDrafts(rows: CriterionRow[]): CriterionDraft[] {
  return rows.map((r) => ({
    key: `c-${r.id}`,
    id: r.id,
    category: r.category ?? "",
    name: r.name,
    weight: r.weight === null ? "" : String(r.weight),
    maxScore: String(r.maxScore),
  }));
}

/** Settings ng Midterm o Final Evaluation sa napiling semester: ano ang gagawin ng student at ang criteria */
export function EvaluationSettingsDialog({ open, onOpenChange, semesterId, evaluationKey, title }: Props) {
  const base = `/coordinator/evaluations/${evaluationKey}`;
  const isFinal = evaluationKey === "FINAL_EVALUATION";
  const [settings, setSettings] = useState<Settings | null>(null);
  const [mode, setMode] = useState<EvaluationMode>(null);
  const [rows, setRows] = useState<CriterionDraft[]>([]);
  const [criteriaDirty, setCriteriaDirty] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!open) return;
    let cancelled = false;
    api
      .get<Settings>(`${base}/settings`, { params: { semesterId } })
      .then((res) => {
        if (cancelled) return;
        setSettings(res.data);
        setMode(res.data.mode ?? null);
        setRows(toDrafts(res.data.criteria));
        setCriteriaDirty(false);
        setLoadError("");
        setError("");
      })
      .catch((err) => {
        if (!cancelled) setLoadError(getErrorMessage(err, "Couldn't load the evaluation settings."));
      });
    return () => {
      cancelled = true;
    };
  }, [open, base, semesterId]);

  const total = weightTotal(rows);

  async function save() {
    if (!settings) return;
    setError("");
    if (isFinal && criteriaDirty && total !== 100) {
      setError(`The weights must add up to 100. They now add up to ${total}.`);
      return;
    }
    setSaving(true);
    try {
      let next = settings;
      if ((settings.mode ?? null) !== mode) {
        next = (await api.put<Settings>(`${base}/settings`, { mode }, { params: { semesterId } })).data;
      }
      if (criteriaDirty) {
        next = (
          await api.put<Settings>(
            `${base}/criteria`,
            {
              criteria: rows.map((r) => ({
                id: r.id,
                category: r.category.trim() || null,
                name: r.name.trim(),
                weight: isFinal ? Number(r.weight) : null,
                maxScore: isFinal ? null : Number(r.maxScore) || null,
              })),
            },
            { params: { semesterId } },
          )
        ).data;
      }
      setSettings(next);
      setRows(toDrafts(next.criteria));
      setCriteriaDirty(false);
      notify.success(`${title} settings saved.`);
      onOpenChange(false);
    } catch (err) {
      setError(getErrorMessage(err, "Couldn't save the settings."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onOpenChange={(o) => { if (!saving) onOpenChange(o); }}>
      <DialogContent className="max-h-[calc(100dvh-1rem)] max-w-[calc(100%-1rem)] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>{title} settings</DialogTitle>
          <DialogDescription>These settings apply to this semester only.</DialogDescription>
        </DialogHeader>

        {loadError && <p role="alert" className="text-sm text-destructive">{loadError}</p>}
        {!settings && !loadError && <Skeleton className="h-80 w-full" />}

        {settings && (
          <div className="flex flex-col gap-5">
            <section className="flex flex-col gap-2" aria-labelledby="eval-mode-title">
              <h3 id="eval-mode-title" className="text-sm font-semibold">What the student does</h3>
              <div role="radiogroup" aria-labelledby="eval-mode-title" className="flex flex-col gap-2">
                {MODES.map((m) => (
                  <label
                    key={String(m.value)}
                    className={cn(
                      "flex cursor-pointer items-start gap-3 rounded-lg border p-3 text-sm",
                      mode === m.value && "border-primary bg-primary/5",
                    )}
                  >
                    <input
                      type="radio"
                      name="eval-mode"
                      className="mt-1 h-4 w-4"
                      checked={mode === m.value}
                      onChange={() => setMode(m.value)}
                    />
                    <span>
                      <span className="block font-medium">{m.label}</span>
                      <span className="block text-xs text-muted-foreground">{m.preview}</span>
                    </span>
                  </label>
                ))}
              </div>
            </section>

            <section className="flex flex-col gap-2" aria-labelledby="eval-criteria-title">
              <div className="flex flex-wrap items-baseline justify-between gap-2">
                <h3 id="eval-criteria-title" className="text-sm font-semibold">Criteria</h3>
                {isFinal && (
                  <span className={cn("text-xs tabular-nums", total === 100 ? "text-muted-foreground" : "font-medium text-destructive")}>
                    Total weight: {total} / 100
                  </span>
                )}
              </div>
              {settings.started > 0 && (
                <p className="flex items-start gap-1.5 rounded-lg border border-amber-500/40 bg-amber-500/10 p-2.5 text-xs text-amber-700 dark:text-amber-400">
                  <TriangleAlert className="mt-0.5 h-3.5 w-3.5 shrink-0" />
                  {settings.started} student{settings.started === 1 ? " has" : "s have"} started this evaluation. Edits apply to new
                  scores; turned-in evaluations keep their original criteria.
                </p>
              )}
              <CriteriaEditor
                isFinal={isFinal}
                rows={rows}
                defaultMax={settings.defaultMax}
                onChange={(next) => {
                  setRows(next);
                  setCriteriaDirty(true);
                }}
              />
            </section>

            {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
          </div>
        )}

        <DialogFooter>
          <Button type="button" variant="outline" disabled={saving} onClick={() => onOpenChange(false)}>Cancel</Button>
          <Button type="button" disabled={saving || !settings} onClick={() => void save()}>
            {saving ? "Saving..." : "Save settings"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
