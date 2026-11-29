import {
  Area, AreaChart, Bar, BarChart, CartesianGrid, Cell, Label, Pie, PieChart, PolarAngleAxis, PolarGrid,
  Radar, RadarChart, XAxis, YAxis,
} from "recharts";
import {
  ChartContainer, ChartLegend, ChartLegendContent, ChartTooltip, ChartTooltipContent, type ChartConfig,
} from "@/components/ui/chart";
import { cn } from "@/lib/utils";

/** 1200 -> "1.2K": maikli para hindi maputol ang axis */
const compact = (v: number) =>
  typeof v === "number" ? new Intl.NumberFormat(undefined, { notation: "compact", maximumFractionDigits: 1 }).format(v) : v;

const short = (max: number) => (v: string) => (typeof v === "string" && v.length > max ? `${v.slice(0, max - 1)}…` : v);

/** Donut na may kabuuan sa gitna; half = kalahating bilog (gaya ng "Order Status" sa reference) */
export function DonutChart({
  data, config, centerLabel, half = false,
}: {
  data: { key: string; label: string; value: number }[];
  config: ChartConfig;
  centerLabel: string;
  half?: boolean;
}) {
  const sum = data.reduce((s, d) => s + d.value, 0);
  const rows = data.filter((d) => d.value > 0).map((d) => ({ ...d, fill: `var(--color-${d.key})` }));
  return (
    <ChartContainer config={config} className={cn("mx-auto w-full", half ? "aspect-[2/1] max-h-[200px]" : "aspect-square max-h-[240px]")}>
      <PieChart>
        <ChartTooltip cursor={false} content={<ChartTooltipContent nameKey="key" hideLabel />} />
        <Pie data={rows} dataKey="value" nameKey="key" innerRadius={half ? "105%" : "58%"} outerRadius={half ? "150%" : "85%"} strokeWidth={2}
          startAngle={half ? 180 : 90} endAngle={half ? 0 : -270} cy={half ? "85%" : "50%"}>
          {rows.map((r) => <Cell key={r.key} fill={r.fill} />)}
          <Label
            content={({ viewBox }) => {
              if (!viewBox || !("cx" in viewBox) || !("cy" in viewBox)) return null;
              // Kalahating bilog: ang bilang ay nasa loob ng arko, sa itaas ng gitna
              const cy = (viewBox.cy ?? 0) - (half ? 30 : 0);
              return (
                <text x={viewBox.cx} y={cy} textAnchor="middle" dominantBaseline="middle">
                  <tspan x={viewBox.cx} y={cy} className={half ? "fill-foreground text-xl font-semibold" : "fill-foreground text-2xl font-semibold"}>{sum}</tspan>
                  <tspan x={viewBox.cx} y={cy + (half ? 18 : 20)} className="fill-muted-foreground text-[10px] uppercase tracking-wide">{centerLabel}</tspan>
                </text>
              );
            }}
          />
        </Pie>
        <ChartLegend content={<ChartLegendContent nameKey="key" className="flex-wrap gap-y-1" />} />
      </PieChart>
    </ChartContainer>
  );
}

/** Pahalang na bar (mahahabang label: section, company, requirement); taas ay ayon sa dami ng row */
export function HBarChart({
  data, config, valueKey = "value", labelWidth = 110, colorKey,
}: {
  data: Record<string, string | number>[];
  config: ChartConfig;
  valueKey?: string;
  labelWidth?: number;
  /** Key sa config para sa kulay; kapag wala, ang valueKey */
  colorKey?: string;
}) {
  const height = Math.max(120, data.length * 30 + 30);
  return (
    <ChartContainer config={config} className="aspect-auto w-full" style={{ height }}>
      <BarChart data={data} layout="vertical" margin={{ left: 0, right: 16 }}>
        <CartesianGrid horizontal={false} />
        <XAxis type="number" allowDecimals={false} tickLine={false} axisLine={false} tickFormatter={compact} />
        <YAxis type="category" dataKey="label" width={labelWidth} tickLine={false} axisLine={false}
          tickFormatter={short(Math.floor(labelWidth / 6.5))} interval={0} />
        <ChartTooltip cursor={false} content={<ChartTooltipContent />} />
        <Bar dataKey={valueKey} fill={`var(--color-${colorKey ?? valueKey})`} radius={4} />
      </BarChart>
    </ChartContainer>
  );
}

/** Patayong bar; isa o higit pang serye (grouped) */
export function VBarChart({
  data, config, xKey, series, formatX,
}: {
  data: Record<string, string | number>[];
  config: ChartConfig;
  xKey: string;
  series: string[];
  formatX?: (v: string) => string;
}) {
  return (
    <ChartContainer config={config} className="aspect-auto h-[220px] w-full">
      <BarChart data={data} margin={{ left: -16, right: 8 }}>
        <CartesianGrid vertical={false} />
        <XAxis dataKey={xKey} tickLine={false} axisLine={false} tickMargin={8} tickFormatter={formatX} />
        <YAxis allowDecimals={false} tickLine={false} axisLine={false} width={44} tickFormatter={compact} />
        <ChartTooltip cursor={false} content={<ChartTooltipContent />} />
        {series.length > 1 && <ChartLegend content={<ChartLegendContent />} />}
        {series.map((k) => <Bar key={k} dataKey={k} fill={`var(--color-${k})`} radius={4} />)}
      </BarChart>
    </ChartContainer>
  );
}

/** Patong-patong na bar (status); horizontal para sa mahahabang pangalan */
export function StackedBarChart({
  data, config, keys, horizontal = false, formatX, labelWidth = 120,
}: {
  data: Record<string, string | number>[];
  config: ChartConfig;
  keys: readonly string[];
  horizontal?: boolean;
  formatX?: (v: string) => string;
  labelWidth?: number;
}) {
  const last = keys[keys.length - 1];
  if (horizontal) {
    const height = Math.max(140, data.length * 32 + 60);
    return (
      <ChartContainer config={config} className="aspect-auto w-full" style={{ height }}>
        <BarChart data={data} layout="vertical" margin={{ left: 0, right: 16 }}>
          <CartesianGrid horizontal={false} />
          <XAxis type="number" allowDecimals={false} tickLine={false} axisLine={false} tickFormatter={compact} />
          <YAxis type="category" dataKey="label" width={labelWidth} tickLine={false} axisLine={false}
            tickFormatter={short(Math.floor(labelWidth / 6.5))} interval={0} />
          <ChartTooltip cursor={false} content={<ChartTooltipContent />} />
          <ChartLegend content={<ChartLegendContent className="flex-wrap gap-y-1" />} />
          {keys.map((k) => (
            <Bar key={k} dataKey={k} stackId="a" fill={`var(--color-${k})`} radius={k === last ? [0, 4, 4, 0] : 0} />
          ))}
        </BarChart>
      </ChartContainer>
    );
  }
  return (
    <ChartContainer config={config} className="aspect-auto h-[240px] w-full">
      <BarChart data={data} margin={{ left: -16, right: 8 }}>
        <CartesianGrid vertical={false} />
        <XAxis dataKey="label" tickLine={false} axisLine={false} tickMargin={8} tickFormatter={formatX} />
        <YAxis allowDecimals={false} tickLine={false} axisLine={false} width={44} tickFormatter={compact} />
        <ChartTooltip cursor={false} content={<ChartTooltipContent />} />
        <ChartLegend content={<ChartLegendContent className="flex-wrap gap-y-1" />} />
        {keys.map((k) => (
          <Bar key={k} dataKey={k} stackId="a" fill={`var(--color-${k})`} radius={k === last ? [4, 4, 0, 0] : 0} />
        ))}
      </BarChart>
    </ChartContainer>
  );
}

/** Trend sa paglipas ng panahon (step area, gaya ng "Sales Pipeline" sa reference) */
export function AreaTrend({
  data, config, xKey, yKey, formatX,
}: {
  data: Record<string, string | number>[];
  config: ChartConfig;
  xKey: string;
  yKey: string;
  formatX?: (v: string) => string;
}) {
  return (
    <ChartContainer config={config} className="aspect-auto h-[220px] w-full">
      <AreaChart data={data} margin={{ left: -16, right: 8, top: 8 }}>
        <defs>
          <linearGradient id={`fill-${yKey}`} x1="0" y1="0" x2="0" y2="1">
            <stop offset="5%" stopColor={`var(--color-${yKey})`} stopOpacity={0.35} />
            <stop offset="95%" stopColor={`var(--color-${yKey})`} stopOpacity={0.03} />
          </linearGradient>
        </defs>
        <CartesianGrid vertical={false} />
        <XAxis dataKey={xKey} tickLine={false} axisLine={false} tickMargin={8} tickFormatter={formatX} minTickGap={16} />
        <YAxis allowDecimals={false} tickLine={false} axisLine={false} width={44} tickFormatter={compact} />
        <ChartTooltip cursor={false} content={<ChartTooltipContent />} />
        <Area type="step" dataKey={yKey} stroke={`var(--color-${yKey})`} strokeWidth={2} fill={`url(#fill-${yKey})`} />
      </AreaChart>
    </ChartContainer>
  );
}

/** Radar ng karaniwang % kada criterion */
export function RadarCriteria({ data, config }: { data: { name: string; pct: number }[]; config: ChartConfig }) {
  return (
    <ChartContainer config={config} className="mx-auto aspect-square max-h-[300px] w-full">
      <RadarChart data={data} outerRadius="68%">
        <ChartTooltip cursor={false} content={<ChartTooltipContent />} />
        <PolarGrid />
        <PolarAngleAxis dataKey="name" tickFormatter={short(14)} tick={{ fontSize: 10 }} />
        <Radar dataKey="pct" fill="var(--color-pct)" fillOpacity={0.45} stroke="var(--color-pct)" strokeWidth={2} />
      </RadarChart>
    </ChartContainer>
  );
}

/**
 * Heatmap (CSS grid, hindi Recharts): mas madilim = mas marami. Gumagana sa light at dark dahil
 * hinahalo ang kulay ng text (foreground) sa transparent. Nag-i-scroll pahalang sa maliit na screen.
 */
export function Heatmap({
  rows, columns, cells, formatColumn,
}: {
  rows: string[];
  columns: string[];
  cells: number[][];
  formatColumn?: (v: string) => string;
}) {
  const max = Math.max(1, ...cells.flat());
  return (
    <div className="overflow-x-auto">
      <div
        className="grid min-w-max gap-1 text-xs"
        style={{ gridTemplateColumns: `minmax(96px, auto) repeat(${columns.length}, 28px)` }}
      >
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
              const level = v === 0 ? 0 : 12 + Math.round((v / max) * 78);
              return (
                <span
                  key={c}
                  className="h-6 rounded-[4px] border border-border/40"
                  style={{ background: level ? `color-mix(in oklch, var(--foreground) ${level}%, transparent)` : undefined }}
                  title={`${r}, week of ${formatColumn ? formatColumn(c) : c}: ${v}`}
                />
              );
            })}
          </div>
        ))}
      </div>
      <div className="mt-3 flex items-center gap-2 text-[10px] text-muted-foreground">
        <span>Fewer</span>
        {[0, 25, 50, 75, 90].map((l) => (
          <span key={l} className="h-3 w-5 rounded-[3px] border border-border/40"
            style={{ background: l ? `color-mix(in oklch, var(--foreground) ${l}%, transparent)` : undefined }} />
        ))}
        <span>More</span>
      </div>
    </div>
  );
}
