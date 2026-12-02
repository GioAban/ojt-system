import { useEffect, useState } from "react";
import { Building2 } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { cn } from "@/lib/utils";

/** GET /coordinator/students/{id}/company-history (pinakabago ang una) */
interface Period {
  id: number;
  company: string | null;
  department: string | null;
  startedAt: string | null;
  startEstimated: boolean;
  endedAt: string | null;
  endReason: string | null;
  reason: string | null;
  changedBy: string | null;
  source: string | null;
  dtrs: number;
  weeklyReports: number;
  evaluations: number;
  /** Batch 11: dahilan ng pag-alis, petsa ng training sa panahong ito at mga binagong petsa */
  endNote?: string | null;
  trainingStart?: string | null;
  trainingEnd?: string | null;
  dateChanges?: DateChange[];
}

interface DateChange {
  field: "start" | "end";
  oldValue: string | null;
  newValue: string | null;
  changedBy: string | null;
  reason: string | null;
  at: string | null;
}

const END: Record<string, string> = {
  transferred: "Moved to another company",
  unassigned: "Company removed",
  completed: "OJT completed",
};

function day(iso: string | null) {
  if (!iso) return "";
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleDateString(undefined, { year: "numeric", month: "short", day: "numeric" });
}

/** Kasaysayan ng company ng student: hindi binubura ang luma; bawat lipat ay bagong panahon */
export function CompanyHistory({ studentId }: { studentId: number }) {
  const [rows, setRows] = useState<Period[] | null>(null);
  const [error, setError] = useState("");

  useEffect(() => {
    let cancelled = false;
    api
      .get<Period[]>(`/coordinator/students/${studentId}/company-history`)
      .then((res) => { if (!cancelled) { setRows(res.data); setError(""); } })
      .catch((err) => { if (!cancelled) setError(getErrorMessage(err, "Couldn't load the company history.")); });
    return () => {
      cancelled = true;
    };
  }, [studentId]);

  return (
    <section className="border-t pt-4" aria-labelledby={`history-${studentId}`}>
      <h3 id={`history-${studentId}`} className="mb-3 text-sm font-semibold">Company history</h3>
      {error && <p className="text-sm text-muted-foreground">{error}</p>}
      {!error && rows === null && <p className="text-sm text-muted-foreground">Loading...</p>}
      {rows && rows.length === 0 && <p className="text-sm text-muted-foreground">No company yet.</p>}
      {rows && rows.length > 0 && (
        <ol className="relative flex flex-col gap-4 border-l pl-4">
          {rows.map((p) => {
            const current = p.endedAt === null;
            const work = [
              p.dtrs > 0 && `${p.dtrs} DTR month${p.dtrs === 1 ? "" : "s"}`,
              p.weeklyReports > 0 && `${p.weeklyReports} weekly report${p.weeklyReports === 1 ? "" : "s"}`,
              p.evaluations > 0 && `${p.evaluations} evaluation${p.evaluations === 1 ? "" : "s"}`,
            ].filter(Boolean);
            return (
              <li key={p.id} className="relative">
                <span aria-hidden
                  className={cn("absolute -left-[21px] top-1 h-2.5 w-2.5 rounded-full border-2 border-background",
                    current ? "bg-primary" : "bg-muted-foreground/50")} />
                <p className="flex items-start gap-1.5 text-sm font-medium">
                  <Building2 className="mt-0.5 h-4 w-4 shrink-0 text-muted-foreground" aria-hidden />
                  <span className="min-w-0">
                    {p.company ?? "Company"}{p.department ? ` · ${p.department}` : ""}
                    {current && <span className="ml-2 rounded-full bg-primary/10 px-1.5 py-0.5 text-[11px] text-primary">Current</span>}
                  </span>
                </p>
                <p className="mt-0.5 text-xs text-muted-foreground">
                  {p.startEstimated ? "Start date not recorded" : day(p.startedAt)} – {current ? "present" : day(p.endedAt)}
                  {p.endReason && END[p.endReason] ? ` · ${END[p.endReason]}` : ""}
                </p>
                {(p.changedBy || p.reason) && (
                  <p className="mt-0.5 text-xs text-muted-foreground">
                    {p.changedBy ? `By ${p.changedBy}` : ""}{p.changedBy && p.reason ? ": " : ""}{p.reason ?? ""}
                  </p>
                )}
                {p.endNote && <p className="mt-0.5 text-xs text-muted-foreground">Reason: {p.endNote}</p>}
                {(p.trainingStart || p.trainingEnd) && (
                  <p className="mt-0.5 text-xs text-muted-foreground">
                    Training: {p.trainingStart ? day(p.trainingStart) : "not set"} – {p.trainingEnd ? day(p.trainingEnd) : "not set"}
                  </p>
                )}
                {work.length > 0 && <p className="mt-0.5 text-xs text-muted-foreground">During this period: {work.join(", ")}</p>}
                {(p.dateChanges ?? []).length > 0 && (
                  <ul className="mt-1 flex flex-col gap-0.5 border-l-2 border-dashed pl-2 text-xs text-muted-foreground">
                    {(p.dateChanges ?? []).map((c, i) => (
                      <li key={i}>
                        {c.field === "start" ? "Start" : "End"} of training: {c.oldValue ? day(c.oldValue) : "not set"} →{" "}
                        {c.newValue ? day(c.newValue) : "not set"}
                        {c.changedBy ? ` · ${c.changedBy}` : ""}
                        {c.at ? `, ${day(c.at)}` : ""}
                        {c.reason ? ` · ${c.reason}` : ""}
                      </li>
                    ))}
                  </ul>
                )}
              </li>
            );
          })}
        </ol>
      )}
    </section>
  );
}
