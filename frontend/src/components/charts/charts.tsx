import {
  Area, AreaChart, Bar, BarChart, CartesianGrid, Cell, Label, LabelList, Pie, PieChart, XAxis, YAxis,
} from "recharts";
import {
  ChartContainer, ChartLegend, ChartLegendContent, ChartTooltip, ChartTooltipContent, type ChartConfig,
} from "@/components/ui/chart";
import { cn } from "@/lib/utils";
import { AXIS, barsHeight, CHART_HEIGHT, RADIUS, TONE, Y_WIDTH, type ChartSize, type Tone } from "@/lib/charts/config";
import { formatAxis, formatValue, shorten, type Unit } from "@/lib/charts/format";
import { useCompactChart } from "@/lib/charts/useCompactChart";

/**
 * Mga chart ng Dashboard at Analytics. Iisang itsura: pareho ang axis (12px, walang linya), grid (dashed, isang
 * direksyon), tooltip (dot), legend (sa ibaba), radius (4px), taas bawat laki, at numero (lib/charts/format).
 */

type Row = Record<string, string | number>;

const GRID_DASH = "3 3";
const LABEL_CHAR = 6.5;

function tooltip(unit: Unit, hideLabel = false) {
  return (
    <ChartTooltipContent
      indicator="dot"
      hideLabel={hideLabel}
      formatter={(value, name, item) => (
        <div className="flex w-full items-center justify-between gap-3">
          <span className="flex items-center gap-1.5 text-muted-foreground">
            <span className="h-2 w-2 shrink-0 rounded-[2px]" style={{ background: item.color ?? item.payload?.fill }} />
            {String(item.payload?.[`${String(name)}Label`] ?? name)}
          </span>
          <span className="font-mono font-medium tabular-nums text-foreground">{formatValue(Number(value), unit)}</span>
        </div>
      )}
    />
  );
}

function legend() {
  // Ayos ng serye (hindi alpabeto): On time, Late, Missing, Not yet due; For Approval → Completed
  return <ChartLegend verticalAlign="bottom" itemSorter={null} content={<ChartLegendContent className="flex-wrap gap-x-3 gap-y-1 text-xs" />} />;
}

/** Pahalang na bar: mahahabang label (section, company, requirement). Isang serye; may bilang sa dulo ng bar. */
export function BarsH({
  data, config, valueKey = "value", labelWidth = 120, unit = "count", tones,
}: {
  data: Row[];
  config: ChartConfig;
  valueKey?: string;
  labelWidth?: number;
  unit?: Unit;
  /** Kulay bawat bar (hal. status); kapag wala, ang kulay ng valueKey */
  tones?: Tone[];
}) {
  const compact = useCompactChart();
  const width = compact ? Math.min(labelWidth, 96) : labelWidth;
  return (
    <ChartContainer config={config} className="aspect-auto w-full" style={{ height: barsHeight(data.length) }}>
      <BarChart data={data} layout="vertical" margin={{ left: 0, right: 40, top: 4, bottom: 4 }} barCategoryGap={6}>
        <CartesianGrid horizontal={false} strokeDasharray={GRID_DASH} />
        <XAxis type="number" allowDecimals={unit !== "count"} {...AXIS} tickFormatter={formatAxis} hide={compact} />
        <YAxis type="category" dataKey="label" width={width} {...AXIS} interval={0}
          tickFormatter={shorten(Math.floor(width / LABEL_CHAR))} />
        <ChartTooltip cursor={false} content={tooltip(unit, false)} />
        <Bar dataKey={valueKey} fill={`var(--color-${valueKey})`} radius={RADIUS} maxBarSize={22}>
          {tones && data.map((_, i) => <Cell key={i} fill={TONE[tones[i] ?? "series"]} />)}
          <LabelList dataKey={valueKey} position="right" offset={6} className="fill-foreground text-xs tabular-nums"
            formatter={(v: unknown) => formatValue(Number(v), unit)} />
        </Bar>
      </BarChart>
    </ChartContainer>
  );
}

/**
 * Patayong bar; isa o higit pang serye (grouped). Sa phone, kapag mahaba ang mga label, nagiging pahalang para mabasa.
 */
export function BarsV({
  data, config, xKey, series, formatX, unit = "count", size = "md", longLabels = false,
}: {
  data: Row[];
  config: ChartConfig;
  xKey: string;
  series: string[];
  formatX?: (v: string) => string;
  unit?: Unit;
  size?: ChartSize;
  /** Mahahabang label (section, semester): pahalang sa phone */
  longLabels?: boolean;
}) {
  const compact = useCompactChart();
  if (compact && longLabels) {
    const rows = data.map((r) => ({ ...r, label: formatX ? formatX(String(r[xKey])) : String(r[xKey]) }));
    const height = Math.min(420, Math.max(160, rows.length * series.length * 22 + 70));
    return (
      <ChartContainer config={config} className="aspect-auto w-full" style={{ height }}>
        <BarChart data={rows} layout="vertical" margin={{ left: 0, right: 12, top: 4, bottom: 4 }}>
          <CartesianGrid horizontal={false} strokeDasharray={GRID_DASH} />
          <XAxis type="number" allowDecimals={unit !== "count"} {...AXIS} tickFormatter={formatAxis} />
          <YAxis type="category" dataKey="label" width={96} {...AXIS} interval={0} tickFormatter={shorten(14)} />
          <ChartTooltip cursor={false} content={tooltip(unit)} />
          {series.length > 1 && legend()}
          {series.map((k) => <Bar key={k} dataKey={k} fill={`var(--color-${k})`} radius={RADIUS} maxBarSize={18} />)}
        </BarChart>
      </ChartContainer>
    );
  }
  return (
    <ChartContainer config={config} className={cn("aspect-auto w-full", CHART_HEIGHT[size])}>
      <BarChart data={data} margin={{ left: 0, right: 8, top: 8 }}>
        <CartesianGrid vertical={false} strokeDasharray={GRID_DASH} />
        <XAxis dataKey={xKey} {...AXIS} tickFormatter={formatX} interval="preserveStartEnd" minTickGap={8} />
        <YAxis allowDecimals={unit !== "count"} {...AXIS} width={Y_WIDTH} tickFormatter={formatAxis} />
        <ChartTooltip cursor={false} content={tooltip(unit)} />
        {series.length > 1 && legend()}
        {series.map((k) => <Bar key={k} dataKey={k} fill={`var(--color-${k})`} radius={[RADIUS, RADIUS, 0, 0]} maxBarSize={40} />)}
      </BarChart>
    </ChartContainer>
  );
}

/** Patong-patong na bar (status). percent = bawat bar ay 100% (bahagi ng kabuuan). */
export function StackedBars({
  data, config, keys, horizontal = false, percent = false, formatX, labelWidth = 120, size = "md", compactHeight = false,
}: {
  data: Row[];
  config: ChartConfig;
  keys: readonly string[];
  horizontal?: boolean;
  percent?: boolean;
  formatX?: (v: string) => string;
  labelWidth?: number;
  size?: ChartSize;
  /** Isang bar lang (bahagi ng kabuuan): mas mababa */
  compactHeight?: boolean;
}) {
  const compact = useCompactChart();
  const last = keys[keys.length - 1];
  const tickPct = (v: number) => `${Math.round(v * 100)}%`;
  if (horizontal) {
    const width = compact ? Math.min(labelWidth, 96) : labelWidth;
    const height = compactHeight ? 110 : Math.min(460, Math.max(120, data.length * 30 + 70));
    return (
      <ChartContainer config={config} className="aspect-auto w-full" style={{ height }}>
        <BarChart data={data} layout="vertical" stackOffset={percent ? "expand" : undefined}
          margin={{ left: 0, right: 12, top: 4, bottom: 4 }} barCategoryGap={6}>
          <CartesianGrid horizontal={false} strokeDasharray={GRID_DASH} />
          <XAxis type="number" allowDecimals={percent} {...AXIS} tickFormatter={percent ? tickPct : formatAxis}
            domain={percent ? [0, 1] : undefined} ticks={percent ? [0, 0.25, 0.5, 0.75, 1] : undefined} />
          <YAxis type="category" dataKey="label" width={width} {...AXIS} interval={0} hide={width === 0}
            tickFormatter={shorten(Math.floor(Math.max(width, 1) / LABEL_CHAR))} />
          <ChartTooltip cursor={false} content={tooltip("count")} />
          {legend()}
          {keys.map((k) => (
            <Bar key={k} dataKey={k} stackId="a" fill={`var(--color-${k})`} maxBarSize={22}
              radius={k === last ? [0, RADIUS, RADIUS, 0] : 0} stroke="var(--card)" strokeWidth={1} />
          ))}
        </BarChart>
      </ChartContainer>
    );
  }
  return (
    <ChartContainer config={config} className={cn("aspect-auto w-full", CHART_HEIGHT[size])}>
      <BarChart data={data} stackOffset={percent ? "expand" : undefined} margin={{ left: 0, right: 8, top: 8 }}>
        <CartesianGrid vertical={false} strokeDasharray={GRID_DASH} />
        <XAxis dataKey="label" {...AXIS} tickFormatter={formatX} interval="preserveStartEnd" minTickGap={8} />
        <YAxis allowDecimals={percent} {...AXIS} width={Y_WIDTH} tickFormatter={percent ? tickPct : formatAxis}
          domain={percent ? [0, 1] : undefined} ticks={percent ? [0, 0.25, 0.5, 0.75, 1] : undefined} />
        <ChartTooltip cursor={false} content={tooltip("count")} />
        {legend()}
        {keys.map((k) => (
          <Bar key={k} dataKey={k} stackId="a" fill={`var(--color-${k})`} maxBarSize={40}
            radius={k === last ? [RADIUS, RADIUS, 0, 0] : 0} stroke="var(--card)" strokeWidth={1} />
        ))}
      </BarChart>
    </ChartContainer>
  );
}

/** Isang 100% na bar (bahagi ng kabuuan) na may legend na may bilang at porsiyento */
export function ShareBar({ data, config, keys }: { data: Record<string, number>; config: ChartConfig; keys: readonly string[] }) {
  const total = keys.reduce((s, k) => s + (data[k] ?? 0), 0);
  return (
    <div>
      <StackedBars data={[{ label: "All", ...data }]} config={config} keys={keys} horizontal percent labelWidth={0} compactHeight />
      <p className="sr-only">
        {keys.map((k) => `${String(config[k]?.label ?? k)}: ${data[k] ?? 0}`).join(", ")} of {total}
      </p>
    </div>
  );
}

/** Pagbabago sa paglipas ng panahon (step area) */
export function AreaTrend({
  data, config, xKey, yKey, formatX, unit = "count", size = "md",
}: {
  data: Row[];
  config: ChartConfig;
  xKey: string;
  yKey: string;
  formatX?: (v: string) => string;
  unit?: Unit;
  size?: ChartSize;
}) {
  return (
    <ChartContainer config={config} className={cn("aspect-auto w-full", CHART_HEIGHT[size])}>
      <AreaChart data={data} margin={{ left: 0, right: 8, top: 8 }}>
        <defs>
          <linearGradient id={`fill-${yKey}`} x1="0" y1="0" x2="0" y2="1">
            <stop offset="5%" stopColor={`var(--color-${yKey})`} stopOpacity={0.3} />
            <stop offset="95%" stopColor={`var(--color-${yKey})`} stopOpacity={0.03} />
          </linearGradient>
        </defs>
        <CartesianGrid vertical={false} strokeDasharray={GRID_DASH} />
        <XAxis dataKey={xKey} {...AXIS} tickFormatter={formatX} minTickGap={16} />
        <YAxis allowDecimals={unit !== "count"} {...AXIS} width={Y_WIDTH} tickFormatter={formatAxis} />
        <ChartTooltip cursor={false} content={tooltip(unit)} />
        <Area type="step" dataKey={yKey} stroke={`var(--color-${yKey})`} strokeWidth={2} fill={`url(#fill-${yKey})`} />
      </AreaChart>
    </ChartContainer>
  );
}

/** Donut na may kabuuan sa gitna (bahagi ng kabuuan, kaunting kategorya) */
export function Donut({
  data, config, centerLabel, size = "md",
}: {
  data: { key: string; label: string; value: number }[];
  config: ChartConfig;
  centerLabel: string;
  size?: ChartSize;
}) {
  const sum = data.reduce((s, d) => s + d.value, 0);
  const rows = data.filter((d) => d.value > 0).map((d) => ({ ...d, fill: `var(--color-${d.key})` }));
  return (
    <ChartContainer config={config} className={cn("mx-auto aspect-auto w-full", CHART_HEIGHT[size])}>
      <PieChart>
        <ChartTooltip cursor={false} content={<ChartTooltipContent nameKey="key" hideLabel indicator="dot" />} />
        <Pie data={rows} dataKey="value" nameKey="key" innerRadius="55%" outerRadius="80%" strokeWidth={2}
          stroke="var(--card)" paddingAngle={rows.length > 1 ? 1 : 0}>
          {rows.map((r) => <Cell key={r.key} fill={r.fill} />)}
          <Label
            content={({ viewBox }) => {
              if (!viewBox || !("cx" in viewBox) || !("cy" in viewBox)) return null;
              const cy = viewBox.cy ?? 0;
              return (
                <text x={viewBox.cx} y={cy} textAnchor="middle" dominantBaseline="middle">
                  <tspan x={viewBox.cx} y={cy - 4} className="fill-foreground text-xl font-semibold">{sum}</tspan>
                  <tspan x={viewBox.cx} y={cy + 14} className="fill-muted-foreground text-[10px] uppercase tracking-wide">{centerLabel}</tspan>
                </text>
              );
            }}
          />
        </Pie>
        {legend()}
      </PieChart>
    </ChartContainer>
  );
}

/** Heatmap (CSS grid): mas madilim na asul = mas marami. Nag-i-scroll pahalang sa maliit na screen. */
export function Heatmap({
  rows, columns, cells, formatColumn,
}: {
  rows: string[];
  columns: string[];
  cells: number[][];
  formatColumn?: (v: string) => string;
}) {
  const max = Math.max(1, ...cells.flat());
  const shade = (level: number) => (level ? `color-mix(in oklch, ${TONE.series} ${level}%, transparent)` : undefined);
  return (
    <div className="overflow-x-auto">
      <div className="grid min-w-max gap-1 text-xs" style={{ gridTemplateColumns: `minmax(96px, auto) repeat(${columns.length}, 28px)` }}>
        <span />
        {columns.map((c, i) => (
          <span key={c} className="text-center text-[10px] text-muted-foreground" title={c}>
            {i % 2 === 0 ? (formatColumn ? formatColumn(c) : c) : ""}
          </span>
        ))}
        {rows.map((r, ri) => (
          <div key={r} className="contents">
            <span className="truncate pr-2 text-muted-foreground">{r}</span>
            {columns.map((c, ci) => {
              const v = cells[ri]?.[ci] ?? 0;
              const level = v === 0 ? 0 : 15 + Math.round((v / max) * 80);
              return (
                <span key={c} className="h-6 rounded-[4px] border border-border/50" style={{ background: shade(level) }}
                  title={`${r}, week of ${formatColumn ? formatColumn(c) : c}: ${v}`} />
              );
            })}
          </div>
        ))}
      </div>
      <div className="mt-3 flex items-center gap-2 text-[10px] text-muted-foreground">
        <span>Fewer</span>
        {[0, 30, 55, 75, 95].map((l) => (
          <span key={l} className="h-3 w-5 rounded-[3px] border border-border/50" style={{ background: shade(l) }} />
        ))}
        <span>More</span>
      </div>
    </div>
  );
}
