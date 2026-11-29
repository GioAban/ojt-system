import { useEffect, useRef, useState } from "react";
import { Lock } from "lucide-react";
import { cn } from "@/lib/utils";
import { CountBadge } from "@/components/companies/CountBadge";

export interface TabDef<K extends string> {
  key: K;
  label: string;
  /** Bilang ng hindi pa nagagawa; may pulang bilog kapag higit sa 0 */
  count?: number;
  /** Naka-lock pa (hal. hindi pa Deployed). Pwede pa ring buksan para makita ang paliwanag. */
  locked?: boolean;
}

interface Props<K extends string> {
  tabs: TabDef<K>[];
  value: K;
  onChange: (key: K) => void;
  size?: "md" | "sm";
  label: string;
}

/**
 * Simpleng tab bar na may warning count sa bawat tab.
 * Sa maliit na screen: naii-scroll pakanan, may anino sa gilid kapag may nakatagong tab,
 * at laging nakikita ang napiling tab.
 */
export function TabBar<K extends string>({ tabs, value, onChange, size = "md", label }: Props<K>) {
  const listRef = useRef<HTMLDivElement>(null);
  const [edges, setEdges] = useState({ left: false, right: false });

  // Kung may tab na hindi kita sa kaliwa o kanan (para sa anino)
  useEffect(() => {
    const el = listRef.current;
    if (!el) return;
    const update = () => {
      const left = el.scrollLeft > 2;
      const right = el.scrollLeft + el.clientWidth < el.scrollWidth - 2;
      setEdges((prev) => (prev.left === left && prev.right === right ? prev : { left, right }));
    };
    // Sa susunod na frame (pagkatapos ma-layout), hindi habang nire-render
    const frame = requestAnimationFrame(update);
    el.addEventListener("scroll", update, { passive: true });
    const observer = typeof ResizeObserver === "undefined" ? null : new ResizeObserver(update);
    observer?.observe(el);
    return () => {
      cancelAnimationFrame(frame);
      el.removeEventListener("scroll", update);
      observer?.disconnect();
    };
  }, [tabs.length]);

  // Ang napiling tab ay laging kita (hal. Post-Deployment sa 360 px)
  useEffect(() => {
    const active = listRef.current?.querySelector<HTMLElement>('[aria-selected="true"]');
    active?.scrollIntoView({ block: "nearest", inline: "nearest" });
  }, [value]);

  return (
    <div className="relative max-w-full">
      <div
        ref={listRef}
        role="tablist"
        aria-label={label}
        className={cn(
          "flex max-w-full snap-x gap-1 overflow-x-auto overscroll-x-contain border-b [scrollbar-width:thin]",
          size === "sm" && "border-b-0",
        )}
      >
        {tabs.map((t) => {
          const active = t.key === value;
          return (
            <button
              key={t.key}
              type="button"
              role="tab"
              aria-selected={active}
              onClick={() => onChange(t.key)}
              className={cn(
                "inline-flex shrink-0 snap-start items-center gap-2 whitespace-nowrap text-sm font-medium transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring",
                size === "md"
                  ? cn("-mb-px border-b-2 px-3 py-2.5 sm:px-4 pointer-coarse:py-3", active ? "border-primary text-foreground" : "border-transparent text-muted-foreground hover:text-foreground")
                  : cn("rounded-full border px-3 py-1.5 pointer-coarse:py-2.5", active ? "border-primary bg-primary/10 text-foreground" : "text-muted-foreground hover:bg-muted"),
              )}
            >
              {t.locked && <Lock className="h-3 w-3" aria-label="Locked" />}
              {t.label}
              <CountBadge count={t.count ?? 0} />
            </button>
          );
        })}
      </div>
      {/* Anino sa gilid: may tab pa sa kabila (i-swipe) */}
      {edges.left && (
        <span aria-hidden="true" className="pointer-events-none absolute inset-y-0 left-0 w-6 bg-gradient-to-r from-background to-transparent" />
      )}
      {edges.right && (
        <span aria-hidden="true" className="pointer-events-none absolute inset-y-0 right-0 w-8 bg-gradient-to-l from-background to-transparent" />
      )}
    </div>
  );
}
