import { useEffect, useState } from "react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { cn } from "@/lib/utils";
import type { ComplianceCategory, EvaluationState, StudentComplianceData } from "@/types/compliance";
import { STATUS_CONFIG } from "@/components/tracking/statusConfig";
import { SegmentedProgress } from "@/components/progress/SegmentedProgress";
import { Skeleton } from "@/components/ui/skeleton";

function fmt(n: number | null | undefined) {
  if (n === null || n === undefined) return "—";
  return Number.isInteger(n) ? String(n) : n.toFixed(2).replace(/\.?0+$/, "");
}

/** "2 for checking · 1 returned" */
function countsText(c: ComplianceCategory) {
  const parts: string[] = [];
  if (c.counts.forChecking > 0) parts.push(`${c.counts.forChecking} for checking`);
  if (c.counts.invalid > 0) parts.push(`${c.counts.invalid} returned`);
  if (c.unit === "checked" && c.counts.assigned > 0) parts.push(`${c.counts.assigned} not submitted`);
  return parts.join(" · ");
}

function value(c: ComplianceCategory) {
  if (c.total === 0) return "Nothing yet";
  if (c.unit === "hours") return `${fmt(c.done)} / ${fmt(c.total)} h`;
  return `${c.done}/${c.total} ${c.unit}`;
}

function EvaluationChip({ label, state }: { label: string; state: EvaluationState }) {
  const text =
    state === null ? "Not set up" : state === "CLOSED" ? "Not open yet" : STATUS_CONFIG[state].label;
  const cls = state && state !== "CLOSED" ? STATUS_CONFIG[state].chipClass : "border-border bg-muted text-muted-foreground";
  return (
    <div className="flex items-center justify-between gap-2 text-sm">
      <span>{label}</span>
      <span className={cn("rounded-full border px-2 py-0.5 text-xs font-medium", cls)}>{text}</span>
    </div>
  );
}

/**
 * Buod ng nagawa ng student (iisa para sa Students drawer, Applicants View, Companies at Company information).
 * Pareho ang bilang sa Progress page ng student.
 */
export function StudentCompliance({ studentId }: { studentId: number }) {
  const [data, setData] = useState<StudentComplianceData | null>(null);
  const [error, setError] = useState("");

  useEffect(() => {
    let cancelled = false;
    api
      .get<StudentComplianceData>(`/coordinator/students/${studentId}/compliance`)
      .then((res) => {
        if (!cancelled) setData(res.data);
      })
      .catch((err) => {
        if (!cancelled) setError(getErrorMessage(err, "Couldn't load the progress."));
      });
    return () => {
      cancelled = true;
    };
  }, [studentId]);

  if (error) return <p className="text-sm text-muted-foreground">{error}</p>;
  if (!data || data.studentId !== studentId) {
    return (
      <div className="flex flex-col gap-2" aria-busy="true">
        <Skeleton className="h-6 w-full" />
        <Skeleton className="h-4 w-3/4" />
        <Skeleton className="h-4 w-2/3" />
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-3">
      <SegmentedProgress percent={data.overall} label="Overall progress" segments={12} />
      <ul className="flex flex-col gap-2.5">
        {data.categories.map((c) => {
          const extra = countsText(c);
          return (
            <li key={c.key} className="flex flex-col gap-1">
              <div className="flex items-center justify-between gap-2 text-sm">
                <span>{c.label}</span>
                <span className="shrink-0 tabular-nums text-muted-foreground">{value(c)}</span>
              </div>
              <div className="h-1.5 w-full overflow-hidden rounded-full bg-muted" aria-hidden>
                <div className="h-full rounded-full bg-primary" style={{ width: `${c.percent}%` }} />
              </div>
              {extra && <p className="text-xs text-amber-700 dark:text-amber-400">{extra}</p>}
            </li>
          );
        })}
      </ul>
      <div className="flex flex-col gap-1.5 border-t pt-3">
        <div className="flex items-center justify-between gap-2 text-sm">
          <span>Hours rendered</span>
          <span className="tabular-nums text-muted-foreground">
            {fmt(data.hours.rendered)} / {data.hours.required === null ? "—" : fmt(data.hours.required)} h
          </span>
        </div>
        <EvaluationChip label="Midterm evaluation" state={data.evaluations.midterm} />
        <EvaluationChip label="Final evaluation" state={data.evaluations.final} />
      </div>
    </div>
  );
}
