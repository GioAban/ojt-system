import { useEffect, useRef, useState, type KeyboardEvent, type ReactNode } from "react";
import axios from "axios";
import { Check, Pencil } from "lucide-react";
import { getErrorMessage } from "@/lib/errors";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";

interface EditableCellProps {
  value: string | null;
  label: string;
  kind?: "text" | "tel" | "date" | "multiline" | "number" | "email";
  placeholder?: string;
  maxLength?: number;
  validate?: (value: string) => string | null;
  display?: (value: string) => ReactNode;
  /**
   * Isinusulat ang bagong halaga. Ang `previous` ay ibinibigay lang kapag pinili ng user ang "Overwrite" pagkatapos ng
   * conflict (ang halagang nakita niya ngayon sa system); kung hindi, ang tumawag ang bahala (karaniwan ang `value`).
   */
  onSave: (value: string, previous?: string | null) => Promise<void>;
  /** Batch 13: maikling tala habang nag-e-edit (hal. "Applies to 4 students at this company.") */
  note?: ReactNode;
  /** Batch 13: kapag may laman, itatanong muna ito bago i-save (hal. pagbabagong tatama sa maraming student) */
  confirm?: string | null;
  /** Batch 13: "Use theirs" pagkatapos ng conflict: ipakita ang halagang nasa system */
  onTakeTheirs?: (current: string | null) => void;
  /** Batch 13: pangalan ng field (data-editable-cell), para sa Tab sa loob ng hanay */
  field?: string;
}

/** 409 { code: "STALE", current } mula sa server: may nagbago bago ang pag-save */
function staleOf(err: unknown): { current: string | null } | null {
  if (!axios.isAxiosError(err) || err.response?.status !== 409) return null;
  const data = err.response.data as { code?: unknown; current?: unknown } | undefined;
  if (!data || typeof data !== "object" || data.code !== "STALE") return null;
  return { current: typeof data.current === "string" ? data.current : null };
}

/** Ang susunod (o naunang) cell na mae-edit sa parehong hanay ng table o card */
function focusSibling(from: HTMLElement | null, step: 1 | -1) {
  const row = from?.closest("tr, li, [data-edit-row]");
  if (!row || !from) return;
  const cells = [...row.querySelectorAll<HTMLElement>("[data-editable-cell]")];
  const i = cells.findIndex((c) => c === from || c.contains(from));
  const next = cells[i + step];
  next?.querySelector<HTMLElement>("button")?.focus();
}

/**
 * Cell na pwedeng i-edit nang direkta: i-click (o Enter), i-type, Enter o i-click ang labas para i-save, Esc para
 * i-cancel, Tab para sa susunod na cell. Batch 13: "Saving…" / "Saved" / error na hindi nawawala ang tinype,
 * tanong bago i-save kapag marami ang tatamaan, at "Someone changed this" (409 STALE) na may Use theirs / Overwrite.
 */
export function EditableCell({
  value,
  label,
  kind = "text",
  placeholder,
  maxLength,
  validate,
  display,
  onSave,
  note,
  confirm,
  onTakeTheirs,
  field,
}: EditableCellProps) {
  const [editing, setEditing] = useState(false);
  const [draft, setDraft] = useState("");
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);
  const [asking, setAsking] = useState(false);
  const [conflict, setConflict] = useState<{ current: string | null } | null>(null);
  const [saved, setSaved] = useState(false);

  const closed = useRef(true);
  const busy = useRef(false);
  const root = useRef<HTMLDivElement>(null);
  const pendingTab = useRef<0 | 1 | -1>(0);

  const current = value ?? "";

  useEffect(() => {
    if (!saved) return;
    const id = window.setTimeout(() => setSaved(false), 2000);
    return () => window.clearTimeout(id);
  }, [saved]);

  function start() {
    closed.current = false;
    setDraft(current);
    setError("");
    setConflict(null);
    setAsking(false);
    setEditing(true);
  }

  function close() {
    closed.current = true;
    setEditing(false);
    setError("");
    setConflict(null);
    setAsking(false);
    const step = pendingTab.current;
    pendingTab.current = 0;
    if (step !== 0) window.setTimeout(() => focusSibling(root.current, step), 0);
  }

  async function save(next: string, previous?: string | null) {
    busy.current = true;
    setSaving(true);
    setError("");
    setConflict(null);
    try {
      await onSave(next, previous);
      close();
      setSaved(true);
    } catch (err) {
      // Hindi isinasara: nananatili ang tinype para masubukan ulit (o Esc para ibalik ang dati)
      const stale = staleOf(err);
      if (stale) setConflict(stale);
      else setError(getErrorMessage(err, "Couldn't save the change."));
      pendingTab.current = 0;
    } finally {
      busy.current = false;
      setSaving(false);
    }
  }

  async function commit(fromBlur = false) {
    if (closed.current || busy.current || asking || conflict) return;

    const next = draft.trim();
    if (next === current.trim()) {
      close();
      return;
    }

    const problem = validate?.(next) ?? null;
    if (problem) {
      setError(problem);
      pendingTab.current = 0;
      return;
    }

    if (confirm) {
      // Sa blur: hindi agad isinusulat; ipinapakita ang tanong
      setAsking(true);
      return;
    }
    if (fromBlur && error) return;
    await save(next);
  }

  function handleKeyDown(e: KeyboardEvent<HTMLInputElement | HTMLTextAreaElement>) {
    if (e.key === "Escape") {
      e.preventDefault();
      pendingTab.current = 0;
      close();
    } else if (e.key === "Enter" && !(kind === "multiline" && e.shiftKey)) {
      e.preventDefault();
      void commit();
    } else if (e.key === "Tab") {
      e.preventDefault();
      pendingTab.current = e.shiftKey ? -1 : 1;
      void commit();
    }
  }

  if (!editing) {
    return (
      <div ref={root} data-editable-cell={field ?? label} className="relative">
        <button
          type="button"
          onClick={start}
          aria-label={`Edit ${label}`}
          title="Click to edit"
          className="group flex w-full items-start gap-1 rounded-md px-2 py-1 text-left outline-none transition-colors hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring"
        >
          <span className="min-w-0 flex-1 break-words wrap-anywhere">
            {current ? (display ? display(current) : current) : (
              <span className="text-muted-foreground">{placeholder ?? "—"}</span>
            )}
          </span>
          {saved ? (
            <Check className="mt-0.5 h-3 w-3 shrink-0 text-[var(--chart-2)]" aria-label="Saved" />
          ) : (
            <Pencil className="mt-0.5 h-3 w-3 shrink-0 text-muted-foreground opacity-0 group-hover:opacity-100 group-focus-visible:opacity-100" />
          )}
        </button>
        <span className="sr-only" aria-live="polite">{saved ? `${label} saved` : ""}</span>
      </div>
    );
  }

  const inputProps = {
    value: draft,
    maxLength,
    autoFocus: true,
    readOnly: saving || asking || Boolean(conflict),
    "aria-label": label,
    "aria-invalid": Boolean(error) || undefined,
    onKeyDown: handleKeyDown,
    onBlur: () => void commit(true),
    onChange: (e: { target: { value: string } }) => {
      setDraft(e.target.value);
      setError("");
    },
  };

  return (
    <div ref={root} data-editable-cell={field ?? label} className="flex flex-col gap-1 px-1">
      {kind === "multiline" ? (
        <Textarea rows={3} {...inputProps} />
      ) : (
        <Input
          type={kind === "date" ? "date" : kind === "tel" ? "tel" : kind === "number" ? "number" : kind === "email" ? "email" : "text"}
          inputMode={kind === "number" ? "decimal" : undefined}
          {...inputProps}
        />
      )}

      {note && !error && !conflict && !asking && <p className="text-xs text-muted-foreground">{note}</p>}
      {error && <p role="alert" className="text-xs text-destructive">{error}</p>}
      {saving && <p className="text-xs text-muted-foreground" aria-live="polite">Saving…</p>}

      {asking && !saving && (
        <div role="alertdialog" aria-label={`Save ${label}?`} className="flex flex-col gap-1.5 rounded-md border bg-muted/40 p-2 text-xs">
          <p>{confirm}</p>
          <div className="flex flex-wrap gap-1.5">
            <Button type="button" size="sm" autoFocus onClick={() => { setAsking(false); void save(draft.trim()); }}>Save</Button>
            <Button type="button" size="sm" variant="ghost" onClick={() => { pendingTab.current = 0; close(); }}>Cancel</Button>
          </div>
        </div>
      )}

      {conflict && !saving && (
        <div role="alert" className="flex flex-col gap-1.5 rounded-md border border-[var(--chart-3)]/50 bg-[var(--chart-3)]/10 p-2 text-xs">
          <p>
            Someone changed this to <strong>{conflict.current?.trim() ? conflict.current : "(blank)"}</strong> while you were editing.
          </p>
          <div className="flex flex-wrap gap-1.5">
            <Button type="button" size="sm" variant="outline" onClick={() => { onTakeTheirs?.(conflict.current); close(); }}>
              Use theirs
            </Button>
            <Button type="button" size="sm" onClick={() => void save(draft.trim(), conflict.current)}>
              Overwrite with mine
            </Button>
          </div>
        </div>
      )}
    </div>
  );
}
