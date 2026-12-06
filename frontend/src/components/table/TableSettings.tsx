import { useId, type ReactNode } from "react";
import { RotateCcw, SlidersHorizontal } from "lucide-react";
import type { SortKey } from "@/hooks/useTableView";
import { Button } from "@/components/ui/button";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { Popover, PopoverContent, PopoverTitle, PopoverTrigger } from "@/components/ui/popover";
import { Sheet, SheetContent, SheetTitle, SheetTrigger } from "@/components/ui/sheet";
import { useIsMobile } from "@/hooks/use-mobile";

export interface SettingsColumn {
  key: string;
  label: string;
  /** Pangkat sa listahan (hal. "Company", "Supervisor") */
  group?: string;
  /** Hindi maitatago */
  locked?: boolean;
}

/**
 * Batch 13: "Advanced settings" ng isang table: mga column (ipakita/itago, Reset to default), ayos (Sort by at
 * Then by), pangkat, at iba pang opsyon (children). Kada coordinator ang naaalala (useHiddenColumns + useTableView).
 */
export function TableSettings({
  columns, hidden, onToggle, onReset, sortOptions, sort, onSortChange, groupOptions, group, onGroupChange, children,
}: {
  columns: SettingsColumn[];
  hidden: Set<string>;
  onToggle: (key: string) => void;
  /** Ibalik ang default na column, ayos at pangkat */
  onReset: () => void;
  sortOptions: { key: string; label: string }[];
  sort: SortKey[];
  onSortChange: (sort: SortKey[]) => void;
  groupOptions?: { value: string; label: string }[];
  group?: string;
  onGroupChange?: (group: string) => void;
  children?: ReactNode;
}) {
  const groups: { name: string; items: SettingsColumn[] }[] = [];
  for (const c of columns) {
    const name = c.group ?? "";
    const g = groups.find((x) => x.name === name);
    if (g) g.items.push(c);
    else groups.push({ name, items: [c] });
  }
  const [first, second] = [sort[0], sort[1]];
  const radioName = useId();

  function setLevel(level: 0 | 1, field: string, desc: boolean) {
    const next = [...sort];
    if (level === 0) {
      next[0] = { field, desc };
      if (next[1]?.field === field) next.splice(1, 1);
    } else if (!field) {
      next.splice(1, 1);
    } else {
      next[1] = { field, desc };
    }
    onSortChange(next.filter(Boolean));
  }

  const body = (
    <>
        <fieldset className="flex flex-col gap-2">
          <legend className="mb-1 text-xs font-medium text-muted-foreground">Columns</legend>
          {groups.map((g) => (
            <div key={g.name} className="flex flex-col gap-1">
              {g.name && <p className="text-[11px] font-medium uppercase tracking-wide text-muted-foreground">{g.name}</p>}
              <div className="grid grid-cols-1 gap-x-3 gap-y-1 sm:grid-cols-2">
                {g.items.map((c) => (
                  <label key={c.key} className="flex min-h-8 items-center gap-2 text-sm">
                    <input type="checkbox" className="size-4 accent-primary" checked={c.locked || !hidden.has(c.key)}
                      disabled={c.locked} onChange={() => onToggle(c.key)} />
                    <span className={c.locked ? "text-muted-foreground" : undefined}>
                      {c.label}{c.locked ? " (always)" : ""}
                    </span>
                  </label>
                ))}
              </div>
            </div>
          ))}
        </fieldset>

        <fieldset className="flex flex-col gap-2 border-t pt-3">
          <legend className="sr-only">Sort</legend>
          <div className="grid grid-cols-[4.5rem_1fr_6.5rem] items-center gap-2 text-sm">
            <span className="text-xs font-medium text-muted-foreground">Sort by</span>
            <NativeSelect aria-label="Sort by" value={first?.field ?? ""}
              onChange={(e) => setLevel(0, e.target.value, first?.desc ?? false)}>
              {sortOptions.map((o) => <NativeSelectOption key={o.key} value={o.key}>{o.label}</NativeSelectOption>)}
            </NativeSelect>
            <NativeSelect aria-label="Sort direction" value={first?.desc ? "desc" : "asc"}
              onChange={(e) => first && setLevel(0, first.field, e.target.value === "desc")}>
              <NativeSelectOption value="asc">A → Z</NativeSelectOption>
              <NativeSelectOption value="desc">Z → A</NativeSelectOption>
            </NativeSelect>
            <span className="text-xs font-medium text-muted-foreground">Then by</span>
            <NativeSelect aria-label="Then by" value={second?.field ?? ""}
              onChange={(e) => setLevel(1, e.target.value, second?.desc ?? false)}>
              <NativeSelectOption value="">Nothing</NativeSelectOption>
              {sortOptions.filter((o) => o.key !== first?.field).map((o) => (
                <NativeSelectOption key={o.key} value={o.key}>{o.label}</NativeSelectOption>
              ))}
            </NativeSelect>
            <NativeSelect aria-label="Then by direction" value={second?.desc ? "desc" : "asc"} disabled={!second}
              onChange={(e) => second && setLevel(1, second.field, e.target.value === "desc")}>
              <NativeSelectOption value="asc">A → Z</NativeSelectOption>
              <NativeSelectOption value="desc">Z → A</NativeSelectOption>
            </NativeSelect>
          </div>
          <p className="text-xs text-muted-foreground">Dates: A → Z is oldest first. Numbers: smallest first. Empty cells are always last.</p>
        </fieldset>

        {groupOptions && onGroupChange && (
          <fieldset className="flex flex-col gap-1 border-t pt-3">
            <legend className="mb-1 text-xs font-medium text-muted-foreground">Group</legend>
            <div className="flex flex-wrap gap-x-4 gap-y-1">
              {groupOptions.map((o) => (
                <label key={o.value} className="flex min-h-8 items-center gap-2 text-sm">
                  <input type="radio" name={radioName} className="size-4 accent-primary" checked={group === o.value}
                    onChange={() => onGroupChange(o.value)} />
                  {o.label}
                </label>
              ))}
            </div>
          </fieldset>
        )}

        {children && <div className="flex flex-col gap-2 border-t pt-3">{children}</div>}
    </>
  );

  // Batch 18: sa phone, bottom sheet; sa mas malaking screen, popover. Iisa ang laman.
  const isMobile = useIsMobile();
  const trigger = (
    <>
      <SlidersHorizontal className="h-3.5 w-3.5" /> Advanced settings
    </>
  );
  const header = (title: ReactNode, sheet = false) => (
    <>
      {/* Sa sheet: may puwang sa kanan para sa X (close) */}
      <div className={sheet ? "flex items-center justify-between gap-2 pr-8" : "flex items-center justify-between gap-2"}>
        {title}
        <Button type="button" variant="ghost" size="sm" onClick={onReset}>
          <RotateCcw className="h-3.5 w-3.5" /> Reset to default
        </Button>
      </div>
      <p className="-mt-2 text-xs text-muted-foreground">Choose the columns you want to see. Your choice is saved.</p>
    </>
  );

  if (isMobile) {
    return (
      <Sheet>
        <SheetTrigger render={<Button type="button" variant="outline" size="sm" />}>{trigger}</SheetTrigger>
        <SheetContent side="bottom" className="max-h-[85dvh] gap-3 overflow-y-auto rounded-t-xl p-4 pt-5">
          {header(<SheetTitle>Advanced settings</SheetTitle>, true)}
          {body}
        </SheetContent>
      </Sheet>
    );
  }

  return (
    <Popover>
      <PopoverTrigger render={<Button type="button" variant="outline" size="sm" />}>{trigger}</PopoverTrigger>
      <PopoverContent align="end" className="max-h-[min(36rem,calc(100dvh-6rem))] w-[min(26rem,calc(100vw-1.5rem))] overflow-y-auto">
        {header(<PopoverTitle>Advanced settings</PopoverTitle>)}
        {body}
      </PopoverContent>
    </Popover>
  );
}
