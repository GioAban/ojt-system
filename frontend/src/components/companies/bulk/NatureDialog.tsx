import { useState } from "react";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { NATURE_OTHER_LABEL } from "@/lib/company";

/** Batch 36 (galing sa company import ng Batch 35): pagpili ng nature para sa maraming row o company */
export function NatureDialog({ count, natures, description, onClose, onApply }: {
  count: number; natures: { id: number; name: string }[]; description: string;
  onClose: () => void; onApply: (id: number, other: string) => void;
}) {
  const [id, setId] = useState("");
  const [other, setOther] = useState("");
  const isOther = natures.find((n) => String(n.id) === id)?.name.trim().toLowerCase() === "other";
  const otherError = isOther && !other.trim() ? "Please specify the nature of business." : "";
  return (
    <Dialog open onOpenChange={(o) => { if (!o) onClose(); }}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle className="pr-8">Set nature ({count})</DialogTitle>
          <DialogDescription>{description}</DialogDescription>
        </DialogHeader>
        <div className="flex flex-col gap-3">
          <NativeSelect aria-label="Nature" className="w-full" value={id} onChange={(e) => setId(e.target.value)}>
            <NativeSelectOption value="">Choose a nature</NativeSelectOption>
            {natures.map((n) => <NativeSelectOption key={n.id} value={String(n.id)}>{n.name}</NativeSelectOption>)}
          </NativeSelect>
          {isOther && (
            <label className="flex flex-col gap-1.5 text-sm">
              <span className="font-medium">{NATURE_OTHER_LABEL}</span>
              <Input value={other} maxLength={100} placeholder="e.g. Hospitality" onChange={(e) => setOther(e.target.value)} />
            </label>
          )}
        </div>
        <DialogFooter>
          <Button type="button" variant="outline" onClick={onClose}>Cancel</Button>
          <Button type="button" disabled={!id || !!otherError} onClick={() => onApply(Number(id), isOther ? other.trim() : "")}>Set nature</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
