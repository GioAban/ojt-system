import type { ReactNode } from "react";
import { CircleAlert } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Popover, PopoverContent, PopoverTitle, PopoverTrigger } from "@/components/ui/popover";
import { METRICS, type MetricId } from "@/lib/metrics/definitions";

/**
 * Ang "!" ng isang numero o chart. Ang laman ay galing sa definitions.ts (iisang pinagkukunan).
 * Popover (hindi Tooltip) para gumana sa tap: Tab para maabot, Enter/Space para buksan, Esc para isara.
 */
export function MetricInfo({ id, detail }: { id: MetricId; detail?: ReactNode }) {
  const m = METRICS[id];
  const also = "alsoSee" in m ? m.alsoSee : undefined;
  return (
    <Popover>
      <PopoverTrigger
        render={
          <Button
            type="button"
            variant="ghost"
            size="icon-sm"
            className="shrink-0 rounded-full text-muted-foreground hover:text-foreground pointer-coarse:size-11"
            aria-label={`About ${m.label}`}
          />
        }
      >
        <CircleAlert className="h-4 w-4" />
      </PopoverTrigger>
      <PopoverContent align="end" className="w-[min(22rem,calc(100vw-2rem))]">
        <PopoverTitle>{m.label}</PopoverTitle>
        <dl className="flex flex-col gap-2 text-xs leading-relaxed">
          <Row term="Shows">{m.shows}</Row>
          <Row term="How it's counted">{m.formula}</Row>
          <Row term="Who's included">
            {m.includes}
            {"excludes" in m && m.excludes ? <> Not included: {m.excludes}</> : null}
          </Row>
          <Row term="Based on">
            {m.basis} {m.scope === "semester" ? "Semester picked at the top of the page." : "Scope and filters picked on Analytics."}
          </Row>
          {also && (
            <Row term="Also see">
              {METRICS[also.id as MetricId]?.label ?? also.id}: {also.why}.
            </Row>
          )}
          {detail && <Row term="Right now">{detail}</Row>}
        </dl>
      </PopoverContent>
    </Popover>
  );
}

function Row({ term, children }: { term: string; children: ReactNode }) {
  return (
    <div>
      <dt className="font-medium text-foreground">{term}</dt>
      <dd className="text-muted-foreground">{children}</dd>
    </div>
  );
}
