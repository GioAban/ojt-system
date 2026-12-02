import { useId, useState, type ElementType, type ReactNode } from "react";
import { Link } from "react-router-dom";
import { RotateCw, Table2 } from "lucide-react";
import { cn } from "@/lib/utils";
import { CHART_HEIGHT, type ChartSize } from "@/lib/charts/config";
import { METRICS, type MetricId } from "@/lib/metrics/definitions";
import { MetricInfo } from "@/components/charts/MetricInfo";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";

export interface TableData {
  columns: string[];
  rows: (string | number)[][];
}

export interface CardState {
  loading?: boolean;
  error?: string;
  onRetry?: () => void;
  empty?: boolean;
  emptyText?: ReactNode;
}

interface ChartCardProps {
  /** Pamagat at "!" galing sa definitions.ts (kailangan) */
  metric: MetricId;
  /** Pamalit na pamagat (hal. may bilang ng araw); default ang label ng metric */
  title?: string;
  icon?: ElementType;
  subtitle?: ReactNode;
  /** Sa kanan ng pamagat: filter, toggle, "View all" */
  actions?: ReactNode;
  count?: { value: number; tone?: "default" | "alert" };
  state?: CardState;
  /** "View data": ang datos bilang table (fallback at para sa screen reader) */
  table?: TableData;
  /** Isang pangungusap na buod para sa screen reader */
  summary?: string;
  /** Maikling tala sa ilalim ng chart (live na bilang; hindi ang paliwanag) */
  footer?: ReactNode;
  /** Live na detalye sa loob ng "!" */
  infoDetail?: ReactNode;
  /** Taas ng skeleton habang naglo-load */
  size?: ChartSize;
  /** Dalawang column mula md */
  wide?: boolean;
  /** Listahan (hindi chart): walang role="img" */
  list?: boolean;
  className?: string;
  children?: ReactNode;
}

/**
 * Iisang card ng lahat ng chart at listahan sa Dashboard at Analytics: pamagat, "!", loading, walang laman, error na
 * may Retry, at "View data" na table.
 */
export function ChartCard({
  metric, title, icon: Icon, subtitle, actions, count, state = {}, table, summary, footer, infoDetail, size = "md",
  wide, list, className, children,
}: ChartCardProps) {
  const [showTable, setShowTable] = useState(false);
  const headingId = useId();
  const label = title ?? METRICS[metric].label;
  const { loading, error, onRetry, empty, emptyText } = state;
  const ready = !loading && !error && !empty;

  return (
    <section className={cn("flex min-w-0 flex-col rounded-xl border bg-card", wide && "md:col-span-2", className)}
      aria-labelledby={headingId}>
      <header className="flex items-center gap-2 border-b px-4 py-3">
        {Icon && <Icon className="h-4 w-4 shrink-0 text-muted-foreground" aria-hidden />}
        <div className="min-w-0 flex-1">
          <h3 id={headingId} className="truncate text-sm font-semibold leading-tight">{label}</h3>
          {subtitle && <p className="mt-0.5 text-xs text-muted-foreground">{subtitle}</p>}
        </div>
        {count !== undefined && (
          <span className={cn("shrink-0 rounded-full px-2 py-0.5 text-xs font-medium tabular-nums",
            count.tone === "alert" && count.value > 0 ? "bg-destructive/10 text-destructive" : "bg-muted text-muted-foreground")}>
            {count.value}
          </span>
        )}
        {actions}
        {ready && table && table.rows.length > 0 && (
          <Button type="button" variant="ghost" size="icon-sm" aria-pressed={showTable}
            aria-label={showTable ? `Show ${label} as a chart` : `Show ${label} as a table`}
            title={showTable ? "Show chart" : "View data"} onClick={() => setShowTable((v) => !v)}>
            <Table2 className="h-4 w-4" />
          </Button>
        )}
        <MetricInfo id={metric} detail={infoDetail} />
      </header>

      <div className={cn("flex min-w-0 flex-1 flex-col p-4", !list && "justify-center")}>
        {loading && <Skeleton className={cn("w-full", CHART_HEIGHT[size])} />}
        {!loading && error && (
          <div className="flex flex-col items-center gap-2 py-8 text-center">
            <p className="text-sm text-muted-foreground">Couldn't load this chart.</p>
            {onRetry && (
              <Button type="button" size="sm" variant="outline" onClick={onRetry}>
                <RotateCw className="h-4 w-4" /> Retry
              </Button>
            )}
          </div>
        )}
        {!loading && !error && empty && (
          <p className="flex flex-1 items-center justify-center rounded-lg border border-dashed px-3 py-8 text-center text-sm text-muted-foreground">
            {emptyText ?? "No data yet."}
          </p>
        )}
        {ready && showTable && table && <DataTable table={table} />}
        {ready && !showTable && (list ? children : (
          <div role="img" aria-label={summary ?? label} className="min-w-0">{children}</div>
        ))}
      </div>

      {footer && ready && <p className="border-t px-4 py-2 text-xs text-muted-foreground">{footer}</p>}
    </section>
  );
}

export function DataTable({ table, className }: { table: TableData; className?: string }) {
  return (
    <div className={cn("max-h-[320px] overflow-auto", className)}>
      <table className="w-full text-sm">
        <thead className="sticky top-0 bg-card text-left text-xs text-muted-foreground">
          <tr>
            {table.columns.map((c, i) => (
              <th key={c} scope="col" className={cn("px-2 py-1.5 font-medium", i > 0 && "text-right")}>{c}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {table.rows.map((r, i) => (
            <tr key={i} className="border-t">
              {r.map((v, j) => (
                <td key={j} className={cn("px-2 py-1.5", j > 0 && "text-right tabular-nums")}>{v}</td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

interface KpiCardProps {
  metric: MetricId;
  title?: string;
  value: string;
  /** Maliit na linya sa ilalim (hal. "34 of 48 students") */
  detail?: ReactNode;
  /** Pagbabago kumpara sa naunang semester; null = wala */
  delta?: number | null;
  icon?: ElementType;
  loading?: boolean;
  /** May link (To do): ang buong numero ay pindutan papunta sa listahan */
  href?: string;
  /** Naka-highlight kapag may kailangang gawin */
  attention?: boolean;
  infoDetail?: ReactNode;
  /** Hal. meter sa ilalim ng numero */
  children?: ReactNode;
  className?: string;
}

/** Isang malaking numero na may "!" (KPI ng Analytics, bilang ng Dashboard, at To do) */
export function KpiCard({
  metric, title, value, detail, delta, icon: Icon, loading, href, attention, infoDetail, children, className,
}: KpiCardProps) {
  const label = title ?? METRICS[metric].label;
  const body = (
    <>
      <p className="line-clamp-2 text-sm leading-snug text-muted-foreground">{label}</p>
      {loading ? (
        <Skeleton className="mt-2 h-8 w-20" />
      ) : (
        <p className="mt-0.5 text-2xl font-semibold tabular-nums leading-tight tracking-tight">{value}</p>
      )}
      {!loading && delta !== undefined && delta !== null && (
        <p className={cn("mt-1 text-xs font-medium", delta >= 0 ? "text-[var(--chart-2)]" : "text-[var(--chart-4)]")}>
          {delta >= 0 ? "+" : ""}{delta} vs previous semester
        </p>
      )}
      {!loading && detail && <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">{detail}</p>}
    </>
  );
  return (
    <div className={cn("flex min-w-0 flex-col gap-3 rounded-xl border bg-card p-4", attention && "border-[var(--chart-3)]/50 bg-[var(--chart-3)]/5", className)}>
      <div className="flex items-start gap-3">
        {Icon && (
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-muted text-muted-foreground">
            <Icon className="h-4 w-4" aria-hidden />
          </span>
        )}
        {href ? (
          <Link to={href} className="min-w-0 flex-1 rounded-md outline-none hover:underline focus-visible:ring-2 focus-visible:ring-ring">
            {body}
          </Link>
        ) : (
          <div className="min-w-0 flex-1">{body}</div>
        )}
        <MetricInfo id={metric} detail={infoDetail} />
      </div>
      {!loading && children}
    </div>
  );
}
