import { Pencil, Sparkles } from "lucide-react";
import { cn } from "@/lib/utils";
import { NATURE_NOT_SPECIFIED } from "@/lib/company";
import { clean, type RowState, type Nature, type ReviewRow, type Status } from "@/lib/companyImport";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { StatusChip } from "./parts";

type Editable = "name" | "address" | "supervisorName" | "supervisorPosition" | "slots";

/**
 * Batch 35: ang review ng company import sa desktop: bawat cell ay nae-edit (Enter o paglabas = tapos, Esc = bawi),
 * at ang status ay nagbabago agad. Ang buong row (kasama ang mga opsyonal na contact) ay nasa RowSheet.
 */
export function ReviewTable({ rows, statusOf, natures, selected, pageAllSelected, onToggle, onTogglePage, onPatch, onOpen }: {
  rows: ReviewRow[];
  statusOf: (id: string) => RowState | undefined;
  natures: Nature[];
  selected: Set<string>;
  pageAllSelected: boolean;
  onToggle: (id: string) => void;
  onTogglePage: () => void;
  onPatch: (id: string, patch: Partial<ReviewRow>) => void;
  onOpen: (id: string) => void;
}) {
  return (
    <div className="overflow-x-auto rounded-xl border">
      <Table className="min-w-[1150px] table-fixed">
        <TableHeader className="sticky top-0 z-10 bg-background">
          <TableRow>
            <TableHead className="w-10">
              <input type="checkbox" className="h-4 w-4 accent-primary" aria-label="Select all on this page"
                checked={pageAllSelected} onChange={onTogglePage} />
            </TableHead>
            <TableHead className="w-14">Line</TableHead>
            <TableHead className="w-[20%]">Company</TableHead>
            <TableHead className="w-[19%]">Address</TableHead>
            <TableHead className="w-[13%]">Supervisor</TableHead>
            <TableHead className="w-[11%]">Position</TableHead>
            <TableHead className="w-44">Nature</TableHead>
            <TableHead className="w-16">Slots</TableHead>
            <TableHead className="w-48">Status</TableHead>
          </TableRow>
        </TableHeader>
        <TableBody>
          {rows.map((r) => {
            const c = statusOf(r.id);
            const status: Status = c?.status ?? "READY";
            const bad = new Set((c?.messages ?? []).map((m) => m.field));
            return (
              <TableRow key={r.id} data-state={selected.has(r.id) ? "selected" : undefined}
                className={cn(status === "EXCLUDED" && "text-muted-foreground")}>
                <TableCell className="align-top">
                  <input type="checkbox" className="mt-2 h-4 w-4 accent-primary" aria-label={`Select line ${r.line}`}
                    checked={selected.has(r.id)} onChange={() => onToggle(r.id)} />
                </TableCell>
                <TableCell className="align-top pt-3 tabular-nums text-muted-foreground">{r.line}</TableCell>
                {(["name", "address", "supervisorName", "supervisorPosition"] as Editable[]).map((f) => (
                  <TableCell key={f} className="align-top">
                    <Cell label={`${f} of line ${r.line}`} value={r[f]} invalid={bad.has(f)}
                      onCommit={(v) => onPatch(r.id, { [f]: v, ...(f === "name" ? { keepName: false, allowSimilar: false } : {}),
                        ...(f === "supervisorName" ? { keepSupervisor: false } : {}) })} />
                  </TableCell>
                ))}
                <TableCell className="align-top">
                  <div className="flex flex-col items-start gap-1">
                    <NativeSelect aria-label={`Nature of line ${r.line}`} size="sm"
                      aria-invalid={bad.has("nature") || bad.has("natureOther")}
                      className={cn("w-full min-w-0", r.natureSuggested && r.natureId != null
                        && "[&_select]:border-dashed [&_select]:border-primary [&_select]:text-primary")}
                      value={r.natureId == null ? "" : String(r.natureId)}
                      onChange={(e) => onPatch(r.id, { natureId: e.target.value ? Number(e.target.value) : null, natureSuggested: false, natureText: "" })}>
                      <NativeSelectOption value="">{r.natureText.trim() ? `“${r.natureText}”?` : NATURE_NOT_SPECIFIED}</NativeSelectOption>
                      {natures.map((n) => <NativeSelectOption key={n.id} value={String(n.id)}>{n.name}</NativeSelectOption>)}
                    </NativeSelect>
                    {r.natureSuggested && r.natureId != null && (
                      <button type="button" aria-label={`Confirm the suggested nature of line ${r.line}`}
                        className="inline-flex items-center gap-1 rounded-md px-1 text-xs text-primary hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                        onClick={() => onPatch(r.id, { natureSuggested: false })}>
                        <Sparkles className="h-3 w-3" aria-hidden /> Suggested · <span className="font-medium">Confirm</span>
                      </button>
                    )}
                  </div>
                </TableCell>
                <TableCell className="align-top">
                  <Cell label={`slots of line ${r.line}`} value={r.slots} invalid={bad.has("slots")} numeric
                    onCommit={(v) => onPatch(r.id, { slots: v })} />
                </TableCell>
                <TableCell className="whitespace-normal align-top">
                  <button type="button" onClick={() => onOpen(r.id)}
                    className="flex w-full flex-col items-start gap-1 rounded-md p-1 text-left hover:bg-muted focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring">
                    <span className="flex items-center gap-1"><StatusChip status={status} /><Pencil className="h-3 w-3 text-muted-foreground" aria-hidden /></span>
                    {c?.messages[0] && status !== "EXCLUDED" && (
                      <span className="line-clamp-2 text-xs text-muted-foreground">{c.messages[0].text}
                        {c.messages.length > 1 ? ` (+${c.messages.length - 1})` : ""}</span>
                    )}
                  </button>
                </TableCell>
              </TableRow>
            );
          })}
        </TableBody>
      </Table>
    </div>
  );
}

/** Cell na nae-edit: uncontrolled (mabilis kahit 500 row); ang key ay ang halaga para lumipat kapag binago sa labas */
function Cell({ label, value, invalid, numeric, onCommit }: {
  label: string; value: string; invalid: boolean; numeric?: boolean; onCommit: (v: string) => void;
}) {
  return (
    <input key={value} aria-label={label} defaultValue={value} aria-invalid={invalid}
      inputMode={numeric ? "numeric" : undefined} maxLength={numeric ? 3 : 1000}
      className={cn("w-full rounded-md border border-transparent bg-transparent px-2 py-1 text-sm outline-none hover:border-input focus:border-ring focus:ring-2 focus:ring-ring/30",
        invalid && "border-destructive/60 bg-destructive/5")}
      onKeyDown={(e) => {
        if (e.key === "Enter") (e.target as HTMLInputElement).blur();
        if (e.key === "Escape") { (e.target as HTMLInputElement).value = value; (e.target as HTMLInputElement).blur(); }
      }}
      onBlur={(e) => {
        const v = numeric ? e.target.value.replace(/\D/g, "") : clean(e.target.value);
        if (v !== value) onCommit(v);
        else e.target.value = value;
      }} />
  );
}
