import { useEffect, useRef, useState } from "react";
import { ChevronLeft, ChevronRight } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { cn } from "@/lib/utils";
import type { TrackingStatus } from "@/types/tracking";
import type { CellDetail, CellResult, ReviewKind, ReviewRating } from "@/types/review";
import {
  RATING_LABEL,
  RATING_ORDER,
  STATUS_CONFIG,
  STATUS_ORDER,
} from "@/components/tracking/statusConfig";
import { EvaluationReview, type EvaluationReviewHandle } from "@/components/evaluation/EvaluationReview";
import { FilePreviewInline } from "@/components/files/FilePreview";
import { StudentPhotoAvatar } from "@/components/students/StudentPhoto";
import { PrivateComments } from "@/components/requirements/PrivateComments";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { RequiredMark } from "@/components/ui/label";
import { Skeleton } from "@/components/ui/skeleton";

interface Props {
  kind: ReviewKind;
  studentId: number;
  itemId: number;
  studentName: string;
  /** Batch 16: "BSIT · C223-C224" (Course code · Subject code) sa ilalim ng pangalan */
  studentCourse?: string;
  itemLabel: string;
  initialStatus: TrackingStatus;
  /** Mensahe sa itaas, hal. kulang ang hours */
  hint?: string;
  /** Midterm o Final Evaluation: ipakita ang signed copy at ang mga score */
  evaluation?: boolean;
  onOpenChange: (open: boolean) => void;
  onSaved: (result: CellResult) => void;
  /** Paglipat sa ibang student sa parehong ayos ng table (Previous / Next, ← / →) */
  nav?: ReviewNav;
  /** Batch 21: hindi para sa student ang requirement: mababasa lang ang ipinasa, hindi mababago ang status */
  readOnly?: string;
}

export interface ReviewNav {
  /** hal. "3 of 24" */
  position: string;
  onPrev?: () => void;
  onNext?: () => void;
  /** Ang susunod na student na naghihintay ng checking; false kung wala na */
  onNextUnchecked?: () => boolean;
}

const AUTO_NEXT_KEY = "tracking-review-auto-next";

const KIND_TITLE: Record<ReviewKind, string> = {
  weekly: "Weekly report",
  dtr: "Daily time record",
  requirement: "Requirement",
};

/** "Dela Cruz, Juan M." → pangalan at apelyido (para sa initials; ang apelyido ang nauuna) */
function nameParts(listName: string) {
  const comma = listName.indexOf(",");
  if (comma < 0) return { firstname: listName, lastname: "" };
  return { firstname: listName.slice(comma + 1).trim(), lastname: listName.slice(0, comma).trim() };
}

/** "View work": tingnan ang na-upload na file ng student, itakda ang status, hours, o evaluation */
export function ReviewDialog({
  kind,
  studentId,
  itemId,
  studentName,
  studentCourse,
  itemLabel,
  initialStatus,
  hint,
  evaluation = false,
  onOpenChange,
  onSaved,
  nav,
  readOnly,
}: Props) {
  // Pagkatapos mag-save: buksan ang susunod na naghihintay ng checking (naaalala sa device na ito)
  const [autoNext, setAutoNext] = useState(() => localStorage.getItem(AUTO_NEXT_KEY) === "1");
  const navRef = useRef(nav);
  useEffect(() => {
    navRef.current = nav;
  });

  // ← / → para lumipat ng student (hindi habang nagta-type)
  useEffect(() => {
    function onKey(e: KeyboardEvent) {
      if (e.altKey || e.ctrlKey || e.metaKey || e.shiftKey) return;
      const t = e.target as HTMLElement | null;
      if (t && (t.closest("input, textarea, select, [contenteditable='true']") || t.isContentEditable)) return;
      if (e.key === "ArrowLeft" && navRef.current?.onPrev) {
        e.preventDefault();
        navRef.current.onPrev();
      } else if (e.key === "ArrowRight" && navRef.current?.onNext) {
        e.preventDefault();
        navRef.current.onNext();
      }
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);
  const evaluationRef = useRef<EvaluationReviewHandle>(null);
  const [detail, setDetail] = useState<CellDetail | null>(null);
  const [loadError, setLoadError] = useState("");
  const [status, setStatus] = useState<TrackingStatus>(initialStatus);
  const [hours, setHours] = useState("");
  const [rating, setRating] = useState<ReviewRating | "NONE">("NONE");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(hint ?? "");

  useEffect(() => {
    let cancelled = false;
    api
      .get<CellDetail>("/coordinator/review/cell", { params: { kind, studentId, itemId } })
      .then((res) => {
        if (cancelled) return;
        setDetail(res.data);
        setStatus(res.data.status);
        setHours(res.data.hours === null ? "" : String(res.data.hours));
        setRating(res.data.rating ?? "NONE");
      })
      .catch((err) => {
        if (!cancelled) setLoadError(getErrorMessage(err, "Couldn't load the submission."));
      });
    return () => {
      cancelled = true;
    };
  }, [kind, studentId, itemId]);

  async function save() {
    setError("");

    let hoursValue: number | null = null;
    if (kind === "dtr") {
      if (hours.trim() !== "") {
        const n = Number(hours);
        if (!Number.isFinite(n) || n < 0 || n > 744) {
          setError("Hours must be between 0 and 744.");
          return;
        }
        hoursValue = n;
      }
      if (status === "CHECKED" && hoursValue === null) {
        setError("Enter the hours rendered before marking this as Checked.");
        return;
      }
    }
    if (kind === "weekly" && status === "CHECKED" && rating === "NONE") {
      setError("Select an evaluation before marking this as Checked.");
      return;
    }

    setSaving(true);
    try {
      // Ang mga iwinasto muna, para hindi mawala kapag naging Checked (naka-lock) na ito
      await evaluationRef.current?.saveIfDirty();
      const res = await api.patch<CellResult>("/coordinator/review/cell", {
        kind,
        studentId,
        itemId,
        status,
        hours: kind === "dtr" ? hoursValue : null,
        clearHours: kind === "dtr" && hoursValue === null,
        rating: kind === "weekly" ? (status === "CHECKED" ? rating : "NONE") : null,
      });
      notify.success(`${studentName}: ${itemLabel} is now ${STATUS_CONFIG[res.data.cell.status].label}.`);
      onSaved(res.data);
      // Diretso sa susunod na naghihintay ng checking, kung naka-on; kung wala na, isara
      if (!(autoNext && nav?.onNextUnchecked && nav.onNextUnchecked())) onOpenChange(false);
    } catch (err) {
      setError(getErrorMessage(err, "Couldn't save the changes."));
    } finally {
      setSaving(false);
    }
  }

  const loading = detail === null && !loadError;
  // Status kapag inalis ang evaluation o hours
  const fallbackStatus: TrackingStatus =
    initialStatus === "INVALID" ? "INVALID" : detail && detail.files.length > 0 ? "FOR_CHECKING" : "ASSIGNED";

  return (
    <Dialog open onOpenChange={onOpenChange}>
      <DialogContent
        className={cn(
          "max-h-[92dvh] overflow-y-auto",
          // Isang column na hindi lumalapad sa nilalaman: ang mga tab ng file (mahahabang pangalan) ay nag-i-scroll
          // sa sariling hanay, hindi ang buong dialog nang patagilid (sa telepono)
          "grid-cols-[minmax(0,1fr)]",
          evaluation ? "sm:max-w-6xl" : "sm:max-w-5xl",
          // Phone: buong screen para may lugar ang preview
          "max-sm:h-dvh max-sm:max-h-dvh max-sm:max-w-full max-sm:rounded-none",
        )}
      >
        <DialogHeader>
          {/* Ang photo ng student (nabubuksan nang mas malaki); initials kapag wala */}
          <div className="flex items-center gap-3">
            <StudentPhotoAvatar studentId={studentId} {...nameParts(studentName)}
              name={studentName} photoVersion={detail?.photoVersion} className="h-10 w-10 text-sm" />
            <div className="flex min-w-0 flex-col gap-2">
              <DialogTitle>{KIND_TITLE[kind]}: {itemLabel}</DialogTitle>
              <DialogDescription>
                {studentName}
                {studentCourse && <span className="text-muted-foreground"> · {studentCourse}</span>}
              </DialogDescription>
            </div>
          </div>
          {nav && (
            <div className="flex flex-wrap items-center gap-2 pt-1">
              <Button type="button" variant="outline" size="sm" disabled={!nav.onPrev} onClick={nav.onPrev}
                aria-label="Previous student" title="Previous student (←)">
                <ChevronLeft className="h-4 w-4" /> Previous
              </Button>
              <span className="text-xs tabular-nums text-muted-foreground" aria-live="polite">{nav.position}</span>
              <Button type="button" variant="outline" size="sm" disabled={!nav.onNext} onClick={nav.onNext}
                aria-label="Next student" title="Next student (→)">
                Next <ChevronRight className="h-4 w-4" />
              </Button>
              {nav.onNextUnchecked && (
                <label className="ml-auto inline-flex items-center gap-2 text-xs text-muted-foreground pointer-coarse:min-h-11">
                  <input
                    type="checkbox"
                    checked={autoNext}
                    onChange={(e) => {
                      setAutoNext(e.target.checked);
                      localStorage.setItem(AUTO_NEXT_KEY, e.target.checked ? "1" : "0");
                    }}
                    className="h-4 w-4"
                  />
                  After saving, open the next one waiting for checking
                </label>
              )}
            </div>
          )}
        </DialogHeader>

        <div
          className={cn(
            "flex flex-col gap-4",
            !evaluation && "md:grid md:grid-cols-[minmax(0,1fr)_minmax(0,22rem)] md:items-start",
          )}
        >
          {evaluation ? (
            <>
              {loading && <Skeleton className="h-96 w-full" />}
              {loadError && <p className="text-sm text-destructive">{loadError}</p>}
              {detail && (
                <EvaluationReview
                  ref={evaluationRef}
                  requirementId={itemId}
                  studentId={studentId}
                  status={detail.status}
                />
              )}
            </>
          ) : (
          <section aria-label="Submitted file" className="flex min-w-0 flex-col gap-2">
            <h3 className="text-sm font-medium">Submitted work</h3>
            {loading && <Skeleton className="h-[50dvh] w-full" />}
            {loadError && <p className="text-sm text-destructive">{loadError}</p>}
            {detail && (
              <FilePreviewInline
                key={`${kind}-${itemId}-${studentId}`}
                tall={false}
                showFileName
                emptyText="Nothing has been submitted yet. You can still set the status (for example, for a paper copy)."
                files={detail.files.map((name, index) => {
                  const link = detail.links?.[index] ?? null;
                  return link
                    ? { name, url: link }
                    : {
                        name,
                        path: `/coordinator/review/file?kind=${kind}&studentId=${studentId}&itemId=${itemId}&index=${index}`,
                      };
                })}
              />
            )}
          </section>
          )}

          <div className="flex min-w-0 flex-col gap-4">
          {readOnly && (
            <p role="note" className="rounded-md border border-dashed bg-muted/40 p-3 text-sm text-muted-foreground">
              {readOnly}
            </p>
          )}
          {!readOnly && kind === "dtr" && (
            <section className="flex flex-col gap-1.5">
              <label htmlFor="review-hours" className="text-sm font-medium">
                Hours rendered
                {/* Kailangan lang kapag Checked */}
                {status === "CHECKED" && <RequiredMark />}
              </label>
              <Input
                id="review-hours"
                type="number"
                inputMode="decimal"
                min={0}
                max={744}
                step="0.5"
                value={hours}
                onChange={(e) => {
                  const value = e.target.value;
                  setHours(value);
                  setError("");
                  // Ang oras ay kasama ng status: may hours = Checked, wala = hindi pa Checked
                  if (value.trim() !== "") setStatus("CHECKED");
                  else if (status === "CHECKED") setStatus(fallbackStatus);
                }}
                className="w-40"
              />
              <p className="text-xs text-muted-foreground">
                Entering hours marks the DTR as Checked, and they count toward the student's total only then. You can
                correct the hours the student entered, or set another status to keep them without approving.
              </p>
            </section>
          )}

          {kind === "weekly" && (
            <section className="flex flex-col gap-1.5">
              <h3 className="text-sm font-medium">Supervisor's evaluation{status === "CHECKED" && <RequiredMark />}</h3>
              <div className="flex flex-wrap gap-1.5">
                {[...RATING_ORDER, "NONE" as const].map((option) => (
                  <Button
                    key={option}
                    type="button"
                    size="sm"
                    variant={rating === option ? "default" : "outline"}
                    onClick={() => {
                      setRating(option);
                      setError("");
                      // Ang evaluation ay kasama ng status: may evaluation = Checked
                      if (option !== "NONE") setStatus("CHECKED");
                      else if (status === "CHECKED") setStatus(fallbackStatus);
                    }}
                  >
                    {option === "NONE" ? "None" : RATING_LABEL[option]}
                  </Button>
                ))}
              </div>
            </section>
          )}

          <section className="flex flex-col gap-1.5" hidden={!!readOnly}>
            <h3 className="text-sm font-medium">Status</h3>
            <div className={cn("grid grid-cols-2 gap-1.5 sm:grid-cols-4", !evaluation && "md:grid-cols-2")}>
              {STATUS_ORDER.map((option) => {
                const config = STATUS_CONFIG[option];
                const active = status === option;
                return (
                  <button
                    key={option}
                    type="button"
                    aria-pressed={active}
                    onClick={() => {
                      setStatus(option);
                      setError("");
                      if (kind === "weekly" && option !== "CHECKED") setRating("NONE");
                      if (option === "CHECKED") {
                        if (kind === "weekly" && rating === "NONE") {
                          setError("Select an evaluation to mark this as Checked.");
                        }
                        if (kind === "dtr" && hours.trim() === "") {
                          setError("Enter the hours rendered to mark this as Checked.");
                        }
                      }
                    }}
                    className={cn(
                      "inline-flex h-9 items-center justify-center gap-1.5 rounded-md border px-2 text-sm font-medium outline-none focus-visible:ring-2 focus-visible:ring-ring",
                      active ? config.chipClass : "text-muted-foreground hover:bg-muted",
                      active && "ring-2 ring-offset-1 ring-offset-background",
                    )}
                  >
                    <config.Icon className="h-4 w-4" />
                    {config.label}
                  </button>
                );
              })}
            </div>
          </section>

          {error && (
            <p role="alert" className="text-sm text-destructive">{error}</p>
          )}

          <PrivateComments
            key={`${kind}-${itemId}-${studentId}`}
            path={
              kind === "requirement"
                ? `/coordinator/requirements/${itemId}/submissions/${studentId}/comments`
                : `/coordinator/requirements/${kind}/${itemId}/submissions/${studentId}/comments`
            }
            studentName={studentName}
          />
          </div>
        </div>

        <DialogFooter>
          <Button type="button" variant="ghost" onClick={() => onOpenChange(false)}>{readOnly ? "Close" : "Cancel"}</Button>
          {!readOnly && (
            <Button type="button" disabled={saving || loading} onClick={() => void save()}>
              {saving ? "Saving..." : "Save"}
            </Button>
          )}
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
