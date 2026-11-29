import { ArrowDown, ArrowUp, Plus, Trash2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { newDraft, type CriterionDraft } from "@/lib/criteriaDraft";

interface Props {
  isFinal: boolean;
  rows: CriterionDraft[];
  onChange: (rows: CriterionDraft[]) => void;
  defaultMax: number;
}

/**
 * Editor ng criteria: naka-grupo ayon sa section (magkakasunod na may parehong section),
 * ↑/↓ para sa ayos (walang drag library), pangalan, max score o weight, at alisin.
 */
export function CriteriaEditor({ isFinal, rows, onChange, defaultMax }: Props) {
  function patch(key: string, change: Partial<CriterionDraft>) {
    onChange(rows.map((r) => (r.key === key ? { ...r, ...change } : r)));
  }
  function move(index: number, by: number) {
    const to = index + by;
    if (to < 0 || to >= rows.length) return;
    const next = [...rows];
    const [item] = next.splice(index, 1);
    next.splice(to, 0, item);
    // Kapag lumipat sa ibang section, sumasama sa section na iyon
    const neighbour = next[to + (by > 0 ? -1 : 1)];
    if (neighbour && neighbour.category !== item.category) next[to] = { ...item, category: neighbour.category };
    onChange(next);
  }
  function renameSection(from: string, to: string, start: number) {
    // Ang magkakasunod lang na nasa section na ito
    const next = [...rows];
    for (let i = start; i < next.length && next[i].category === from; i++) next[i] = { ...next[i], category: to };
    onChange(next);
  }
  function addTo(category: string, afterIndex: number) {
    const next = [...rows];
    next.splice(afterIndex + 1, 0, newDraft(category, defaultMax));
    onChange(next);
  }

  // Mga grupo: magkakasunod na may parehong section
  const groups: { category: string; start: number; items: { row: CriterionDraft; index: number }[] }[] = [];
  rows.forEach((row, index) => {
    const last = groups[groups.length - 1];
    if (last && last.category === row.category) last.items.push({ row, index });
    else groups.push({ category: row.category, start: index, items: [{ row, index }] });
  });

  return (
    <div className="flex flex-col gap-4">
      {groups.map((g) => (
        <fieldset key={`${g.start}-${g.category}`} className="flex flex-col gap-2 rounded-lg border p-3">
          <legend className="sr-only">Section {g.category || "(no section)"}</legend>
          <label className="flex flex-col gap-1 text-xs font-medium text-muted-foreground">
            Section
            <Input
              value={g.category}
              placeholder="No section"
              maxLength={255}
              onChange={(e) => renameSection(g.category, e.target.value, g.start)}
              className="h-9 font-semibold text-foreground"
            />
          </label>
          <ol className="flex flex-col gap-2">
            {g.items.map(({ row, index }) => (
              <li key={row.key} className="grid grid-cols-[minmax(0,1fr)_auto] items-start gap-2 rounded-md bg-muted/40 p-2 sm:grid-cols-[minmax(0,1fr)_6rem_auto]">
                <Input
                  aria-label={`Criterion ${index + 1} name`}
                  value={row.name}
                  placeholder="Criterion name"
                  maxLength={255}
                  onChange={(e) => patch(row.key, { name: e.target.value })}
                  className="col-span-2 sm:col-span-1"
                />
                <label className="flex items-center gap-1 text-xs text-muted-foreground">
                  <span className="sm:sr-only">{isFinal ? "Weight %" : "Max"}</span>
                  <Input
                    aria-label={isFinal ? `Criterion ${index + 1} weight in percent` : `Criterion ${index + 1} maximum rating`}
                    inputMode={isFinal ? "decimal" : "numeric"}
                    value={isFinal ? row.weight : row.maxScore}
                    placeholder={isFinal ? "%" : String(defaultMax)}
                    onChange={(e) => patch(row.key, isFinal ? { weight: e.target.value } : { maxScore: e.target.value })}
                    className="w-20 text-center"
                  />
                </label>
                <div className="flex items-center justify-end gap-1">
                  <Button type="button" variant="ghost" size="icon-sm" aria-label="Move up" disabled={index === 0} onClick={() => move(index, -1)}>
                    <ArrowUp className="h-4 w-4" />
                  </Button>
                  <Button type="button" variant="ghost" size="icon-sm" aria-label="Move down" disabled={index === rows.length - 1} onClick={() => move(index, 1)}>
                    <ArrowDown className="h-4 w-4" />
                  </Button>
                  <Button type="button" variant="ghost" size="icon-sm" aria-label="Remove criterion" disabled={rows.length <= 1}
                    className="text-destructive hover:text-destructive" onClick={() => onChange(rows.filter((r) => r.key !== row.key))}>
                    <Trash2 className="h-4 w-4" />
                  </Button>
                </div>
              </li>
            ))}
          </ol>
          <Button type="button" variant="outline" size="sm" className="self-start"
            onClick={() => addTo(g.category, g.items[g.items.length - 1].index)}>
            <Plus className="h-4 w-4" /> Add criterion
          </Button>
        </fieldset>
      ))}
      <Button type="button" variant="outline" size="sm" className="self-start"
        onClick={() => onChange([...rows, newDraft(`Section ${groups.length + 1}`, defaultMax)])}>
        <Plus className="h-4 w-4" /> Add section
      </Button>
    </div>
  );
}
