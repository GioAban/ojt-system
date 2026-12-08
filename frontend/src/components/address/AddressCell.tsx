import { useState } from "react";
import { Pencil } from "lucide-react";
import { AddressEditDialog } from "@/components/address/AddressEditDialog";
import { UpdateAddressNudge } from "@/components/address/UpdateAddressNudge";
import { type AddressInput, type AddressView, isOldAddress } from "@/lib/address";

/**
 * Batch 29: ang address sa isang table cell o drawer. Ang lapis ay nagbubukas ng address form sa dialog (hindi kasya
 * ang 5 bahagi sa isang cell). Sa lumang tinype na address, may maliit na "Old format. Update address".
 */
export function AddressCell({
  address,
  parts,
  label = "Address",
  dialogTitle,
  description,
  allowText = true,
  required = true,
  editable = true,
  onSave,
}: {
  address: string | null | undefined;
  parts: AddressView | null | undefined;
  label?: string;
  dialogTitle: string;
  description?: React.ReactNode;
  allowText?: boolean;
  required?: boolean;
  editable?: boolean;
  onSave: (payload: { address: string | null; addressParts: AddressInput | null; previous: string }) => Promise<void>;
}) {
  const [open, setOpen] = useState(false);
  const old = isOldAddress(address, parts);
  if (!editable) {
    return <span className="block break-words px-2 py-1">{address || <span className="text-muted-foreground">—</span>}</span>;
  }
  return (
    <div data-editable-cell={label} className="flex flex-col gap-0.5">
      <button
        type="button"
        onClick={() => setOpen(true)}
        aria-label={`Edit ${label}`}
        title="Click to edit"
        className="group flex w-full items-start gap-1 rounded-md px-2 py-1 text-left outline-none transition-colors hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring"
      >
        <span className="min-w-0 flex-1 break-words wrap-anywhere">
          {address || <span className="text-muted-foreground">—</span>}
        </span>
        <Pencil className="mt-0.5 h-3 w-3 shrink-0 text-muted-foreground opacity-0 group-hover:opacity-100 group-focus-visible:opacity-100" />
      </button>
      {old && <UpdateAddressNudge compact className="px-2" onUpdate={() => setOpen(true)} />}
      <AddressEditDialog
        open={open}
        onOpenChange={setOpen}
        title={dialogTitle}
        description={description}
        address={address}
        parts={parts}
        allowText={allowText}
        required={required}
        onSave={onSave}
      />
    </div>
  );
}
