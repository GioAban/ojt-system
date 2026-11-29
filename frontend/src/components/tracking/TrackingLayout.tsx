import { useEffect, useRef, useState, type ReactNode } from "react";
import { cn } from "@/lib/utils";

export interface SummaryItem {
  key: string;
  label: string;
  count: number;
  active: boolean;
  /** Kulay ng chip */
  tone: string;
  onClick: () => void;
}

/** Maliliit na bilang sa itaas ng Tracking; bawat isa ay isang-pindot na filter (pindutin ulit para alisin) */
export function SummaryStrip({ items }: { items: SummaryItem[] }) {
  return (
    <div className="mb-3 flex flex-wrap gap-2" role="group" aria-label="Quick filters">
      {items.map((i) => (
        <button
          key={i.key}
          type="button"
          aria-pressed={i.active}
          onClick={i.onClick}
          className={cn(
            "inline-flex h-8 items-center gap-2 rounded-lg border px-3 text-xs font-medium outline-none transition focus-visible:ring-2 focus-visible:ring-ring pointer-coarse:h-11",
            i.tone,
            i.active && "ring-2 ring-offset-1 ring-offset-background",
            i.count === 0 && !i.active && "opacity-60",
          )}
        >
          {i.label}
          <span className="tabular-nums text-sm font-semibold">{i.count}</span>
        </button>
      ))}
    </div>
  );
}

/**
 * Anino sa kanan (at kaliwa) ng table kapag may column pang nakatago sa labas ng screen.
 * Binabantayan ang scroll ng table container (data-slot="table-container").
 */
export function ScrollShadow({ children, className }: { children: ReactNode; className?: string }) {
  const ref = useRef<HTMLDivElement>(null);
  const [edges, setEdges] = useState({ left: false, right: false });

  useEffect(() => {
    const el = ref.current?.querySelector<HTMLElement>('[data-slot="table-container"]');
    if (!el) return;
    const update = () => {
      const left = el.scrollLeft > 2;
      const right = el.scrollLeft + el.clientWidth < el.scrollWidth - 2;
      setEdges((prev) => (prev.left === left && prev.right === right ? prev : { left, right }));
    };
    const frame = requestAnimationFrame(update);
    el.addEventListener("scroll", update, { passive: true });
    const observer = typeof ResizeObserver === "undefined" ? null : new ResizeObserver(update);
    observer?.observe(el);
    return () => {
      cancelAnimationFrame(frame);
      el.removeEventListener("scroll", update);
      observer?.disconnect();
    };
  }, []);

  return (
    <div ref={ref} className={cn("relative", className)}>
      {children}
      {edges.right && (
        <span aria-hidden="true" className="pointer-events-none absolute inset-y-0 right-0 z-20 w-6 bg-gradient-to-l from-black/10 to-transparent dark:from-black/40" />
      )}
      {edges.left && (
        <span aria-hidden="true" className="pointer-events-none absolute inset-y-0 left-0 z-20 hidden w-4 bg-gradient-to-r from-black/5 to-transparent" />
      )}
    </div>
  );
}
