import { useState, type ElementType, type ReactNode } from "react";
import { RotateCw, Table2 } from "lucide-react";
import { cn } from "@/lib/utils";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";

export interface TableData {
  columns: string[];
  rows: (string | number)[][];
}

interface ChartCardProps {
  title: string;
  description: string;
  icon: ElementType;
  loading: boolean;
  error?: string;
  onRetry?: () => void;
  /** Walang datos sa saklaw: "No data yet." (pareho sa isang semester at sa All time) */
  empty?: boolean;
  /** Maikling paalala sa ilalim (hal. kung paano tinantya) */
  note?: ReactNode;
  /** Sumasakop ng dalawang column sa malapad na screen */
  wide?: boolean;
  /** Ang datos bilang table (para sa screen reader at sa gustong tumingin ng eksaktong bilang) */
  table?: TableData;
  /** Isang pangungusap na buod ng chart para sa screen reader */
  summary?: string;
  children?: ReactNode;
}

/** Isang chart card: pamagat, maikling paliwanag, at sariling loading / walang laman / error na estado */
export function ChartCard({
  title, description, icon: Icon, loading, error, onRetry, empty, note, wide, table, summary, children,
}: ChartCardProps) {
  const [showTable, setShowTable] = useState(false);
  const ready = !loading && !error && !empty;

  return (
    <section
      className={cn("flex min-w-0 flex-col rounded-xl border bg-card", wide && "md:col-span-2")}
      aria-labelledby={`chart-${title}`}
    >
      <header className="flex items-start gap-3 border-b px-4 py-3">
        <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-md border text-muted-foreground">
          <Icon className="h-4 w-4" aria-hidden />
        </span>
        <div className="min-w-0 flex-1">
          <h3 id={`chart-${title}`} className="text-sm font-semibold leading-tight">{title}</h3>
          <p className="mt-0.5 text-xs text-muted-foreground">{description}</p>
        </div>
        {ready && table && table.rows.length > 0 && (
          <Button type="button" variant="ghost" size="icon-sm" aria-pressed={showTable}
            aria-label={showTable ? "Show chart" : "Show as table"} title={showTable ? "Show chart" : "Show as table"}
            onClick={() => setShowTable((v) => !v)}>
            <Table2 className="h-4 w-4" />
          </Button>
        )}
      </header>

      <div className="flex min-h-[220px] flex-1 flex-col justify-center p-4">
        {loading && <Skeleton className="h-[200px] w-full" />}
        {!loading && error && (
          <div className="flex flex-col items-center gap-2 py-8 text-center">
            <p className="text-sm text-muted-foreground">Couldn't load this section.</p>
            {onRetry && (
              <Button type="button" size="sm" variant="outline" onClick={onRetry}>
                <RotateCw className="h-4 w-4" /> Retry
              </Button>
            )}
          </div>
        )}
        {!loading && !error && empty && (
          <p className="py-10 text-center text-sm text-muted-foreground">No data yet.</p>
        )}
        {ready && showTable && table && <DataTable table={table} />}
        {ready && !showTable && (
          <div role="img" aria-label={summary ?? title} className="min-w-0">
            {children}
          </div>
        )}
      </div>

      {note && ready && <p className="border-t px-4 py-2 text-xs text-muted-foreground">{note}</p>}
    </section>
  );
}

function DataTable({ table }: { table: TableData }) {
  return (
    <div className="max-h-[260px] overflow-auto">
      <table className="w-full text-sm">
        <thead className="sticky top-0 bg-card text-left text-xs text-muted-foreground">
          <tr>
            {table.columns.map((c, i) => (
              <th key={c} className={cn("px-2 py-1.5 font-medium", i > 0 && "text-right")}>{c}</th>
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
  label: string;
  value: string;
  /** Maliit na linya sa ilalim (hal. "34 of 48 students") */
  detail?: string;
  /** Pagbabago kumpara sa naunang semester; null = wala */
  delta?: number | null;
  loading: boolean;
}

/** Malaking numero na may maliit na paliwanag (gaya ng KPI cards sa reference) */
export function KpiCard({ label, value, detail, delta, loading }: KpiCardProps) {
  return (
    <div className="min-w-0 rounded-xl border bg-card p-4">
      <p className="text-sm text-muted-foreground">{label}</p>
      {loading ? (
        <>
          <Skeleton className="mt-2 h-8 w-24" />
          <Skeleton className="mt-3 h-4 w-32" />
        </>
      ) : (
        <>
          <p className="mt-1 text-2xl font-semibold tabular-nums tracking-tight sm:text-3xl">{value}</p>
          {delta !== undefined && delta !== null && (
            <p className={cn("mt-2 text-xs font-medium", delta >= 0 ? "text-emerald-700 dark:text-emerald-400" : "text-red-600 dark:text-red-400")}>
              {delta >= 0 ? "+" : ""}{delta} vs previous semester
            </p>
          )}
          {detail && <p className="mt-1 text-xs text-muted-foreground">{detail}</p>}
        </>
      )}
    </div>
  );
}
