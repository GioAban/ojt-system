import { ListChecks, Undo2, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Sheet, SheetContent, SheetHeader, SheetTitle } from "@/components/ui/sheet";

/**
 * Batch 36 (galing sa company import ng Batch 35): bar ng mga napili. Sa desktop ay nasa bar ang mga button; sa phone ay
 * "Actions" na nagbubukas ng bottom sheet. Ginagamit ng import review at ng Company & department list.
 */
export function BulkBarShell({ count, label, mobile, buttons, sheetOpen, onSheetChange, undoLabel, undoDisabled, onUndo, onClear }: {
  count: number;
  /** hal. "3 selected" */
  label: string;
  mobile: boolean;
  buttons: React.ReactNode;
  sheetOpen: boolean;
  onSheetChange: (open: boolean) => void;
  undoLabel: string | null;
  undoDisabled?: boolean;
  onUndo: () => void;
  onClear: () => void;
}) {
  return (
    <>
      {(count > 0 || undoLabel) && (
        <div className="sticky bottom-0 z-20 -mx-1 mt-3 flex flex-wrap items-center gap-2 rounded-xl border bg-background/95 p-2 shadow-lg backdrop-blur pb-[max(env(safe-area-inset-bottom),0.5rem)]">
          {count > 0 && (
            <span className="flex items-center gap-1 text-sm font-medium">
              <ListChecks className="h-4 w-4" aria-hidden /> {label}
              <Button type="button" size="icon-sm" variant="ghost" aria-label="Clear selection" onClick={onClear}><X className="h-4 w-4" /></Button>
            </span>
          )}
          {count > 0 && (mobile
            ? <Button type="button" size="sm" onClick={() => onSheetChange(true)}>Actions</Button>
            : <div className="flex flex-wrap gap-2">{buttons}</div>)}
          {undoLabel && (
            <Button type="button" size="sm" variant="ghost" className="ml-auto" disabled={undoDisabled} onClick={onUndo}>
              <Undo2 className="h-4 w-4" /> Undo: {undoLabel}
            </Button>
          )}
        </div>
      )}

      <Sheet open={sheetOpen} onOpenChange={onSheetChange}>
        <SheetContent side="bottom" className="max-h-[85dvh] gap-3 overflow-y-auto rounded-t-2xl p-4 pb-[max(env(safe-area-inset-bottom),1rem)]">
          <SheetHeader className="p-0">
            <SheetTitle className="pr-8">{label}</SheetTitle>
          </SheetHeader>
          <div className="grid grid-cols-1 gap-2 [&>button]:h-11 [&>button]:justify-start">{buttons}</div>
        </SheetContent>
      </Sheet>
    </>
  );
}
