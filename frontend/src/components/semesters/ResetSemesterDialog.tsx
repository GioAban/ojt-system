import { useEffect, useState } from "react";
import { AlertTriangle } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import {
  RESET_COPY,
  canConfirm,
  confirmError,
  extraWarnings,
  isEmptyPreview,
  previewLines,
  type ResetPreview,
  type ResetResult,
} from "@/lib/semesterReset";
import type { Semester } from "@/types/semester";
import { FormField } from "@/components/forms/FormField";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { Input } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";

/**
 * Batch 24: "Reset data" ng isang semester (director lang; hindi na maibabalik). Ipinapakita ang bilang ng buburahin,
 * hinihingi ang salitang RESET, at hindi maisasara habang tumatakbo.
 */
export function ResetSemesterDialog({
  semester,
  onClose,
  onDone,
}: {
  semester: Semester | null;
  onClose: () => void;
  onDone: (result: ResetResult) => void;
}) {
  const [preview, setPreview] = useState<ResetPreview | null>(null);
  const [loadError, setLoadError] = useState("");
  const [tick, setTick] = useState(0);
  const [word, setWord] = useState("");
  const [running, setRunning] = useState(false);
  const [error, setError] = useState("");

  const id = semester?.id;

  useEffect(() => {
    if (id == null) return;
    let alive = true;
    api
      .get<ResetPreview>(`/director/semesters/${id}/reset-preview`)
      .then((res) => {
        if (alive) {
          setPreview(res.data);
          setLoadError("");
        }
      })
      .catch((err) => {
        if (alive) setLoadError(getErrorMessage(err, "Couldn't load what will be deleted."));
      });
    return () => {
      alive = false;
    };
  }, [id, tick]);

  async function reset() {
    if (!semester || !canConfirm(word)) return;
    setRunning(true);
    setError("");
    try {
      const res = await api.post<ResetResult>(`/director/semesters/${semester.id}/reset`, { confirm: word });
      onDone(res.data);
    } catch (err) {
      setError(getErrorMessage(err, "The reset failed. Nothing was deleted."));
      setRunning(false);
    }
  }

  const warnings = preview ? extraWarnings(preview) : [];
  const wordError = confirmError(word);

  return (
    <AlertDialog
      open={semester !== null}
      onOpenChange={(next) => {
        if (!next && !running) onClose();
      }}
    >
      <AlertDialogContent className="max-h-[90dvh] overflow-y-auto sm:max-w-lg">
        <AlertDialogHeader>
          <AlertDialogTitle>{semester ? RESET_COPY.title(semester.semester) : ""}</AlertDialogTitle>
          <AlertDialogDescription>{RESET_COPY.intro}</AlertDialogDescription>
        </AlertDialogHeader>

        {loadError ? (
          <Alert variant="destructive">
            <AlertDescription className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
              {loadError}
              <Button variant="outline" size="sm" onClick={() => setTick((t) => t + 1)}>
                Retry
              </Button>
            </AlertDescription>
          </Alert>
        ) : !preview ? (
          <div className="flex flex-col gap-2" aria-busy="true">
            {Array.from({ length: 5 }).map((_, i) => (
              <Skeleton key={i} className="h-5 w-full" />
            ))}
          </div>
        ) : (
          <ul className="divide-y rounded-lg border text-sm" aria-label="What will be deleted">
            {previewLines(preview).map((line) => (
              <li key={line.label} className="flex items-center justify-between gap-3 px-3 py-2">
                <span>{line.label}</span>
                <span className="font-medium tabular-nums">{line.count.toLocaleString("en-PH")}</span>
              </li>
            ))}
          </ul>
        )}

        {preview && <p className="text-xs text-muted-foreground">{RESET_COPY.builtIns}</p>}

        {preview && isEmptyPreview(preview) && (
          <p className="text-sm text-muted-foreground">This semester has no records yet.</p>
        )}

        <div className="flex flex-col gap-1.5 text-sm text-destructive" role="alert">
          <p className="flex items-start gap-2">
            <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
            <span>
              <span className="font-semibold">{RESET_COPY.cannotUndo}</span> {RESET_COPY.kept}
            </span>
          </p>
          {warnings.map((w) => (
            <p key={w} className="flex items-start gap-2 font-medium">
              <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
              <span>{w}</span>
            </p>
          ))}
        </div>

        <p className="rounded-lg border bg-muted/50 px-3 py-2 text-sm">
          <span className="font-semibold">{RESET_COPY.backupTitle}</span> {RESET_COPY.backup}
        </p>

        <FormField id="reset-word" label={RESET_COPY.confirmLabel} required hint={RESET_COPY.confirmHint} error={wordError}>
          <Input
            id="reset-word"
            value={word}
            autoComplete="off"
            autoCapitalize="characters"
            spellCheck={false}
            disabled={running}
            aria-invalid={wordError ? true : undefined}
            aria-describedby={wordError ? "reset-word-error" : undefined}
            onChange={(e) => setWord(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === "Enter") {
                e.preventDefault();
                void reset();
              }
            }}
          />
        </FormField>

        {error && (
          <Alert variant="destructive">
            <AlertDescription>{error}</AlertDescription>
          </Alert>
        )}
        {running && <p className="text-sm text-muted-foreground">{RESET_COPY.runningNote}</p>}

        <AlertDialogFooter>
          <AlertDialogCancel disabled={running}>Cancel</AlertDialogCancel>
          <Button
            variant="destructive"
            className="bg-destructive text-white hover:bg-destructive/90 dark:bg-destructive dark:hover:bg-destructive/90"
            disabled={!preview || !canConfirm(word) || running}
            onClick={() => void reset()}
          >
            {running ? RESET_COPY.running : RESET_COPY.button}
          </Button>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}
