import { CheckCircle2, CloudOff, EyeOff, RefreshCw, UserMinus, UserPlus } from "lucide-react";
import type { ReactNode } from "react";
import { namesOf, type Coverage } from "@/lib/reportCoverage";
import { cn } from "@/lib/utils";
import { Button } from "@/components/ui/button";

interface ReportCoverageProps {
  coverage: Coverage;
  semesterName: string;
  offline?: boolean;
  /** "page" = sa itaas ng papel; "preview" = sa preview bago mag-print/PDF/Excel (mas maikli) */
  variant?: "page" | "preview";
  onAdd?: () => void;
  /** Annex D: itala na sadyang hindi isasama */
  onLeaveOut?: () => void;
  onAddBack?: () => void;
  onUpdateRows?: () => void;
  onClearFilters?: () => void;
  /** Listahan: wala itong Delete row, kaya iba ang paliwanag sa mga wala na */
  canDeleteRows?: boolean;
}

const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`;

function Line({ icon, tone = "muted", children, actions }: {
  icon: ReactNode;
  tone?: "attention" | "muted";
  children: ReactNode;
  actions?: ReactNode;
}) {
  return (
    <div className={cn("flex flex-wrap items-start gap-x-3 gap-y-2 px-3 py-2 text-sm",
      tone === "attention" ? "text-foreground" : "text-muted-foreground")}>
      <span className="flex min-w-0 flex-1 basis-64 items-start gap-2">
        <span className={cn("mt-0.5 shrink-0", tone === "attention" && "text-[var(--chart-3)]")} aria-hidden>{icon}</span>
        <span className="min-w-0 break-words">{children}</span>
      </span>
      {actions && <span className="flex flex-wrap gap-2">{actions}</span>}
    </div>
  );
}

/**
 * Batch 15: laging nakikitang linya sa itaas ng naka-save na report (at sa preview bago mag-print, PDF o Excel):
 * sino ang wala sa report, sino ang wala na sa system, at sino ang itinatago ng filter. Hindi ito napi-print.
 */
export function ReportCoverage(p: ReportCoverageProps) {
  const c = p.coverage;
  const compact = p.variant === "preview";
  const lines: ReactNode[] = [];

  if (c.added.length > 0 || c.extraRows > 0) {
    const who = c.added.length > 0
      ? <>{plural(c.added.length, "student")} added since this report was saved {c.added.length === 1 ? "isn't" : "aren't"} in it: <span className="font-medium">{namesOf(c.added, compact ? 3 : 5)}</span>.</>
      : null;
    const rows = c.extraRows > 0
      ? <> {plural(c.extraRows, "new row")} for students already here (for example a new requirement).</>
      : null;
    lines.push(
      <Line key="added" tone="attention" icon={<UserPlus className="h-4 w-4" />}
        actions={<>
          {p.onAdd && <Button type="button" size="sm" onClick={p.onAdd}>Add them</Button>}
          {p.onLeaveOut && c.added.length > 0 && !compact && (
            <Button type="button" size="sm" variant="ghost" onClick={p.onLeaveOut}>Leave them out</Button>
          )}
        </>}>
        {who}{rows}{" "}
        <span className="text-muted-foreground">Your edits are kept.</span>
      </Line>,
    );
  }

  if (c.changedRows > 0) {
    lines.push(
      <Line key="changed" tone="attention" icon={<RefreshCw className="h-4 w-4" />}
        actions={p.onUpdateRows && <Button type="button" size="sm" variant="outline" onClick={p.onUpdateRows}>Update these rows</Button>}>
        The system data changed in {plural(c.changedRows, "row")} since this list was made.{" "}
        <span className="text-muted-foreground">Updating keeps your report-only edits.</span>
      </Line>,
    );
  }

  if (c.gone.length > 0) {
    lines.push(
      <Line key="gone" icon={<UserMinus className="h-4 w-4" />}>
        {plural(c.gone.length, "student")} in this report {c.gone.length === 1 ? "is" : "are"} no longer in your list
        (archived or moved to another semester): {namesOf(c.gone, compact ? 3 : 5)}.{" "}
        {p.canDeleteRows ? "Their rows stay until you delete them." : "Their rows stay; Regenerate from scratch removes them."}
      </Line>,
    );
  }

  if (c.leftOut.length > 0 && !compact) {
    lines.push(
      <Line key="left" icon={<UserMinus className="h-4 w-4" />}
        actions={p.onAddBack && <Button type="button" size="sm" variant="ghost" onClick={p.onAddBack}>Add back</Button>}>
        {plural(c.leftOut.length, "student")} left out of this report on purpose: {namesOf(c.leftOut)}.
      </Line>,
    );
  }

  if (c.hidden > 0) {
    lines.push(
      <Line key="hidden" icon={<EyeOff className="h-4 w-4" />}
        actions={p.onClearFilters && !compact && <Button type="button" size="sm" variant="ghost" onClick={p.onClearFilters}>Clear filters</Button>}>
        Filters hide {plural(c.hidden, "student")} in this report.
      </Line>,
    );
  }

  if (lines.length === 0) {
    lines.push(
      <Line key="ok" icon={<CheckCircle2 className="h-4 w-4" />}>
        All {plural(c.total, "student")} of yours in {p.semesterName || "this semester"} {c.total === 1 ? "is" : "are"} in this report
        {c.archived > 0 ? ` (${plural(c.archived, "archived student")} not included)` : ""}.
      </Line>,
    );
  }

  if (p.offline) {
    lines.push(
      <Line key="offline" icon={<CloudOff className="h-4 w-4" />}>
        Offline: this compares with the student list from your last visit.
      </Line>,
    );
  }

  const attention = c.added.length > 0 || c.extraRows > 0 || c.changedRows > 0;
  return (
    <section aria-label="Students in this report" data-report-coverage
      className={cn("mb-3 divide-y rounded-xl border print:hidden",
        attention ? "border-[color-mix(in_oklab,var(--chart-3)_45%,transparent)] bg-[color-mix(in_oklab,var(--chart-3)_8%,transparent)]" : "bg-muted/30")}>
      {lines}
    </section>
  );
}
