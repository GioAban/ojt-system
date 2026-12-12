import { useState } from "react";
import { SlidersHorizontal, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import {
  Sheet,
  SheetClose,
  SheetContent,
  SheetDescription,
  SheetFooter,
  SheetHeader,
  SheetTitle,
} from "@/components/ui/sheet";
import type { FilterOption } from "@/lib/studentFilters";
import {
  countTrackingFilters,
  STATUS_FILTER_OPTIONS,
  type TrackingFilterOptions,
  type TrackingFilterValue,
} from "@/lib/trackingFilters";
import { cn } from "@/lib/utils";

/** Saklaw ng Status sa view na ito (hal. "Any requirement" at ang mga requirement); null = isa lang (evaluation) */
export interface StatusScope {
  /** Pangalan ng select, hal. "Requirement" */
  label: string;
  /** Hal. "Any requirement" */
  anyLabel: string;
  options: FilterOption[];
}

interface Props {
  value: TrackingFilterValue;
  options: TrackingFilterOptions;
  onChange: (next: TrackingFilterValue) => void;
  /** Inaalis ang lahat ng filter, kasama ang search at ang mga chip ng screen */
  onClear: () => void;
  scope: StatusScope | null;
  shown: number;
  total: number;
  /** May search o chip na nakabukas (para lumabas ang Clear filters kahit walang filter sa bar) */
  extraActive?: boolean;
}

interface FieldDef {
  key: keyof TrackingFilterValue;
  label: string;
  /** Mahahabang pangalan: putol na may ellipsis, buo sa tooltip */
  wide?: boolean;
  options: FilterOption[];
}

/**
 * Ang mga filter ng Tracking, iisa sa lahat ng view. Desktop: isang compact na hanay. Phone: isang "Filters"
 * na button na may bilang ng nakabukas na filter, na nagbubukas ng sheet.
 * Naka-highlight ang nakabukas na filter; "Showing X of Y students" at "Clear filters" ay laging malapit.
 */
export function TrackingFilterBar({ value, options, onChange, onClear, scope, shown, total, extraActive = false }: Props) {
  const [sheetOpen, setSheetOpen] = useState(false);
  const count = countTrackingFilters(value);
  const canClear = count > 0 || extraActive;

  const fields: FieldDef[] = [
    { key: "status", label: "Status", options: STATUS_FILTER_OPTIONS },
    ...(scope && value.status
      ? [{ key: "scope" as const, label: scope.label, wide: true, options: [{ value: "", label: scope.anyLabel }, ...scope.options] }]
      : []),
    { key: "company", label: "Company", wide: true, options: options.company },
    { key: "course", label: "Course", options: options.course },
    { key: "subject", label: "Subject code", options: options.subject },
    { key: "sex", label: "Sex at birth", options: options.sex },
  ];

  function set(key: keyof TrackingFilterValue, v: string) {
    const next = { ...value, [key]: v } as TrackingFilterValue;
    // Bagong status: "Any" ulit ang saklaw kapag inalis ang status
    if (key === "status" && !v) next.scope = "";
    onChange(next);
  }

  function select(f: FieldDef, stacked: boolean) {
    const current = String(value[f.key] ?? "");
    const active = current !== "";
    const selectedLabel = f.options.find((o) => o.value === current)?.label ?? f.options[0]?.label ?? "";
    return (
      <NativeSelect
        key={f.key}
        aria-label={`Filter by ${f.label.toLowerCase()}`}
        title={active ? `${f.label}: ${selectedLabel}` : selectedLabel}
        data-active={active || undefined}
        className={cn(
          stacked ? "w-full" : f.wide ? "w-44 xl:w-52" : "w-auto max-w-44",
          "[&_select]:truncate",
          active && "[&_select]:border-primary [&_select]:bg-primary/10 [&_select]:font-medium [&_select]:text-foreground",
        )}
        value={current}
        onChange={(e) => set(f.key, e.target.value)}
      >
        {f.options.map((o) => (
          <NativeSelectOption key={o.value || "all"} value={o.value} title={o.label}>
            {o.label}
          </NativeSelectOption>
        ))}
      </NativeSelect>
    );
  }

  const showing = (
    <span className="whitespace-nowrap text-xs tabular-nums text-muted-foreground" aria-live="polite" data-showing>
      Showing {shown} of {total} student{total === 1 ? "" : "s"}
    </span>
  );
  const clearButton = (className?: string) => (
    <Button type="button" variant="ghost" size="sm" className={className} onClick={onClear}>
      <X className="h-3.5 w-3.5" />
      Clear filters
    </Button>
  );

  return (
    <div className="mb-3" data-tracking-filters>
      {/* Desktop at tablet: isang hanay */}
      <div className="hidden flex-wrap items-center gap-2 md:flex" role="group" aria-label="Filters">
        <span className="inline-flex items-center gap-1.5 text-xs font-medium text-muted-foreground">
          <SlidersHorizontal className="h-3.5 w-3.5" />
          Filters
        </span>
        {fields.map((f) => select(f, false))}
        <span className="ml-auto inline-flex items-center gap-2">
          {showing}
          {canClear && clearButton()}
        </span>
      </div>

      {/* Phone: isang button na may bilang, at ang sheet */}
      <div className="flex flex-wrap items-center gap-x-2 gap-y-1 md:hidden">
        <Button
          type="button"
          variant={count > 0 ? "default" : "outline"}
          size="sm"
          onClick={() => setSheetOpen(true)}
          aria-label={count > 0 ? `Filters, ${count} on` : "Filters"}
        >
          <SlidersHorizontal className="h-4 w-4" />
          Filters
          {count > 0 && (
            <span className="ml-0.5 inline-flex h-5 min-w-5 items-center justify-center rounded-full bg-background px-1 text-[11px] font-semibold tabular-nums text-foreground">
              {count}
            </span>
          )}
        </Button>
        {canClear && clearButton("h-8 px-2")}
        {/* Sariling hanay ang bilang (walang lumalabas sa gilid ng screen) */}
        <span className="basis-full">{showing}</span>
      </div>

      <Sheet open={sheetOpen} onOpenChange={setSheetOpen}>
        <SheetContent side="bottom" className="max-h-[90dvh] overflow-y-auto md:hidden">
          <SheetHeader>
            <SheetTitle>Filters</SheetTitle>
            <SheetDescription>Only changes which students are shown.</SheetDescription>
          </SheetHeader>
          <div className="flex flex-col gap-3 px-4">
            {fields.map((f) => (
              <label key={f.key} className="flex flex-col gap-1 text-xs font-medium text-muted-foreground">
                {f.label}
                {select(f, true)}
              </label>
            ))}
          </div>
          <SheetFooter>
            <p className="text-center">{showing}</p>
            <div className="grid grid-cols-2 gap-2">
              <Button type="button" variant="outline" disabled={!canClear} onClick={onClear}>
                Clear filters
              </Button>
              <SheetClose render={<Button type="button" />}>Show {shown} student{shown === 1 ? "" : "s"}</SheetClose>
            </div>
          </SheetFooter>
        </SheetContent>
      </Sheet>
    </div>
  );
}
