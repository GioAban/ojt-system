import { useEffect, useRef, useState } from "react";
import { Check, SlidersHorizontal } from "lucide-react";
import { cn } from "@/lib/utils";
import { revealOnce } from "@/lib/columnReveal";
import { Button } from "@/components/ui/button";

export interface ColumnOption {
  key: string;
  label: string;
  /** Pangkat sa menu (hal. "Requirements"); may maliit na heading kapag nagbago */
  group?: string;
}

const PREFIX = "ojt-hidden-columns:";
/** Mga column na nakatago sa simula na naibigay na sa user (para maitago rin ang mga column na idinagdag pagkatapos) */
const SEEN_PREFIX = "ojt-seen-hidden-defaults:";
/** Mga dating nakatago sa simula bago nagkaroon ng SEEN_PREFIX; hindi na ibabalik sa pagkakatago */
const LEGACY_DEFAULTS = ["department"];

/**
 * Batch 11: bawat coordinator ay may sariling pagpili (shared na device). Ang susi ay may email ng may-ari;
 * kapag wala pa, kinokopya ang dating susi (walang may-ari) para hindi mawala ang dating pinili.
 */
function owned(key: string) {
  try {
    const owner = (window.localStorage.getItem("email") ?? "").trim().toLowerCase();
    return owner ? `${owner}:${key}` : key;
  } catch {
    return key;
  }
}

function readList(key: string): string[] | null {
  const raw = window.localStorage.getItem(key);
  if (raw === null) return null;
  const parsed: unknown = JSON.parse(raw);
  return Array.isArray(parsed) ? parsed.filter((v): v is string => typeof v === "string") : null;
}

function read(baseKey: string, fallback: string[]): Set<string> {
  const storageKey = owned(baseKey);
  try {
    if (storageKey !== baseKey && window.localStorage.getItem(PREFIX + storageKey) === null) {
      const legacy = window.localStorage.getItem(PREFIX + baseKey);
      const legacySeen = window.localStorage.getItem(SEEN_PREFIX + baseKey);
      if (legacy !== null) window.localStorage.setItem(PREFIX + storageKey, legacy);
      if (legacySeen !== null) window.localStorage.setItem(SEEN_PREFIX + storageKey, legacySeen);
    }
    const stored = readList(PREFIX + storageKey);
    if (stored === null) {
      window.localStorage.setItem(SEEN_PREFIX + storageKey, JSON.stringify(fallback));
      return new Set(fallback);
    }
    // May naka-save na: ang bagong column na nakatago sa simula (hindi pa nakikita ng user) ay itatago rin
    const seen = new Set(readList(SEEN_PREFIX + storageKey) ?? LEGACY_DEFAULTS);
    const hidden = new Set(stored);
    const fresh = fallback.filter((k) => !seen.has(k));
    if (fresh.length > 0) {
      for (const k of fresh) hidden.add(k);
      write(baseKey, hidden);
    }
    window.localStorage.setItem(SEEN_PREFIX + storageKey, JSON.stringify([...new Set([...seen, ...fallback])]));
    return hidden;
  } catch {
    return new Set(fallback);
  }
}

function write(baseKey: string, hidden: Set<string>) {
  try {
    window.localStorage.setItem(PREFIX + owned(baseKey), JSON.stringify([...hidden]));
  } catch {
    // walang storage: gumagana pa rin hanggang i-refresh ang page
  }
}

const REVEALED_PREFIX = "ojt-revealed:";

/**
 * Batch 18: isang beses (kada coordinator, kada browser) na ipinapakita ang mga column na ito kahit naka-save na
 * nakatago. Pagkatapos, puwede ulit itago at mananatiling nakatago.
 */
function applyReveal(baseKey: string, hidden: Set<string>, reveal?: { id: string; keys: string[] }): Set<string> {
  if (!reveal) return hidden;
  try {
    const mark = `${REVEALED_PREFIX}${owned(baseKey)}:${reveal.id}`;
    const res = revealOnce(hidden, window.localStorage.getItem(mark) !== null, reveal.keys);
    window.localStorage.setItem(mark, "1");
    if (res.changed) write(baseKey, res.hidden);
    return res.hidden;
  } catch {
    return hidden;
  }
}

/** Mga column na itinago ng user. Naaalala ito kada storageKey (hal. kada tab). */
export function useHiddenColumns(storageKey: string, defaultHidden: string[] = [], reveal?: { id: string; keys: string[] }) {
  const [state, setState] = useState(() => ({
    key: storageKey,
    hidden: applyReveal(storageKey, read(storageKey, defaultHidden), reveal),
  }));

  let current = state;
  if (state.key !== storageKey) {
    current = { key: storageKey, hidden: applyReveal(storageKey, read(storageKey, defaultHidden), reveal) };
    setState(current);
  }

  function commit(next: Set<string>) {
    write(storageKey, next);
    setState({ key: storageKey, hidden: next });
  }

  return {
    hidden: current.hidden,
    isHidden: (key: string) => current.hidden.has(key),
    toggle: (key: string) => {
      const next = new Set(current.hidden);
      if (next.has(key)) next.delete(key);
      else next.add(key);
      commit(next);
    },
    setHidden: (keys: string[]) => commit(new Set(keys)),
    showAll: () => commit(new Set()),
  };
}

interface Props {
  options: ColumnOption[];
  hidden: Set<string>;
  onToggle: (key: string) => void;
  onShowAll: () => void;
  onHideAll: () => void;
  /** Teksto ng button (default "Columns"; sa Tracking at Company information: "Advanced settings") */
  label?: string;
}

/** Menu para itago o ipakita ang mga column ng table (iisang kontrol sa Tracking at Company information) */
export function ColumnsMenu({ options, hidden, onToggle, onShowAll, onHideAll, label = "Columns" }: Props) {
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    function onPointerDown(e: PointerEvent) {
      if (ref.current && !ref.current.contains(e.target as Node)) setOpen(false);
    }
    function onKeyDown(e: KeyboardEvent) {
      if (e.key === "Escape") setOpen(false);
    }
    document.addEventListener("pointerdown", onPointerDown);
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("pointerdown", onPointerDown);
      document.removeEventListener("keydown", onKeyDown);
    };
  }, [open]);

  const hiddenCount = options.filter((o) => hidden.has(o.key)).length;

  return (
    <div ref={ref} className="relative">
      <Button
        type="button"
        variant={hiddenCount > 0 ? "default" : "outline"}
        size="sm"
        aria-haspopup="true"
        aria-expanded={open}
        onClick={() => setOpen((v) => !v)}
      >
        <SlidersHorizontal className="h-3.5 w-3.5" />
        {label}
        {hiddenCount > 0 && <span className="text-xs opacity-80">({hiddenCount} hidden)</span>}
      </Button>

      {open && (
        <div
          role="menu"
          className="absolute right-0 z-40 mt-1 w-64 max-w-[calc(100vw-2rem)] rounded-lg border bg-popover p-1 text-popover-foreground shadow-md"
        >
          <div className="flex items-center justify-between px-2 py-1.5">
            <span className="text-xs font-medium text-muted-foreground">Show columns</span>
            <span className="flex gap-1">
              <Button type="button" variant="ghost" size="sm" className="h-6 px-2 text-xs" onClick={onShowAll}>
                Show all
              </Button>
              <Button type="button" variant="ghost" size="sm" className="h-6 px-2 text-xs" onClick={onHideAll}>
                Hide all
              </Button>
            </span>
          </div>
          <div className="max-h-72 overflow-y-auto">
            {options.map((option, index) => {
              const visible = !hidden.has(option.key);
              const heading = option.group && option.group !== options[index - 1]?.group ? option.group : null;
              return (
                <div key={option.key}>
                {heading && (
                  <p className="px-2 pb-1 pt-2 text-[11px] font-medium uppercase tracking-wide text-muted-foreground">{heading}</p>
                )}

                <button
                  type="button"
                  role="menuitemcheckbox"
                  aria-checked={visible}
                  onClick={() => onToggle(option.key)}
                  className="flex w-full items-center gap-2 rounded-md px-2 py-1.5 text-left text-sm outline-none hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring"
                >
                  <span
                    className={cn(
                      "flex h-4 w-4 shrink-0 items-center justify-center rounded border",
                      visible ? "border-primary bg-primary text-primary-foreground" : "border-input",
                    )}
                  >
                    {visible && <Check className="h-3 w-3" />}
                  </span>
                  <span className="truncate">{option.label}</span>
                </button>
                </div>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}
