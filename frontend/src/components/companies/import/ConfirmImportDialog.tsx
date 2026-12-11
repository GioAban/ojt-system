import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";

export interface ImportCounts {
  ready: number;
  duplicate: number;
  excluded: number;
  attention: number;
  withSlots: number;
  unconfirmed: number;
}

/** Batch 35: ang huling tanong bago mag-save, kasama ang mga bilang */
export function ConfirmImportDialog({ counts, semesterName, onClose, onConfirm }: {
  counts: ImportCounts; semesterName: string; onClose: () => void; onConfirm: () => void;
}) {
  const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`;
  return (
    <Dialog open onOpenChange={(o) => { if (!o) onClose(); }}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle className="pr-8">Import {plural(counts.ready, "company", "companies")}?</DialogTitle>
          <DialogDescription>Into {semesterName || "this semester"}, as your companies.</DialogDescription>
        </DialogHeader>
        <ul className="flex flex-col gap-1.5 text-sm">
          <li><span className="font-medium">{counts.ready}</span> will be created</li>
          {counts.duplicate > 0 && <li>{plural(counts.duplicate, "duplicate")} skipped</li>}
          {counts.excluded > 0 && <li>{counts.excluded} excluded</li>}
          {counts.attention > 0 && <li className="text-amber-800 dark:text-amber-300">{counts.attention} need attention and won't be imported</li>}
          <li className="text-muted-foreground">
            {counts.withSlots > 0 ? `${counts.withSlots} get slots; ` : ""}{counts.ready - counts.withSlots} have no slots yet.
          </li>
          {counts.unconfirmed > 0 && (
            <li className="text-muted-foreground">
              {plural(counts.unconfirmed, "nature suggestion")} {counts.unconfirmed === 1 ? "isn't" : "aren't"} confirmed: saved as Not specified.
            </li>
          )}
          <li className="text-muted-foreground">Addresses are saved as typed. You can update each one later (Update address).</li>
        </ul>
        <DialogFooter>
          <Button type="button" variant="outline" onClick={onClose}>Back to review</Button>
          <Button type="button" disabled={counts.ready === 0} onClick={onConfirm}>Import {counts.ready}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
