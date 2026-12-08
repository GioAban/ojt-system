import { useState } from "react";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogBody, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { AddressEditor } from "@/components/address/AddressEditor";
import {
  addressErrorsOf, addressPayload, type AddressErrors, type AddressFormState, type AddressInput, type AddressView,
  initialAddressState, validateAddressState,
} from "@/lib/address";
import { getErrorMessage, getFieldErrors } from "@/lib/errors";

type SavePayload = { address: string | null; addressParts: AddressInput | null; previous: string };

interface Props {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  title: string;
  description?: React.ReactNode;
  address: string | null | undefined;
  parts: AddressView | null | undefined;
  allowText?: boolean;
  required?: boolean;
  /** Ipinapadala sa server; mag-throw ng error ng axios kapag tinanggihan (lalabas ang fieldErrors sa form) */
  onSave: (payload: SavePayload) => Promise<void>;
}

/**
 * Batch 29: ang address form sa isang maliit na dialog (para sa mga table: Company information, ang listahan at
 * ang Students table, at ang Profile ng student), dahil hindi kasya ang 5 bahagi sa isang cell.
 * Kapag lumang tinype na address, bukas agad ang bahagi-bahaging form (walang laman) at nasa itaas ang lumang teksto.
 */
export function AddressEditDialog(props: Props) {
  const [saving, setSaving] = useState(false);
  return (
    <Dialog open={props.open} onOpenChange={(o) => { if (!saving) props.onOpenChange(o); }}>
      <DialogContent size="lg">
        {/* Bago ang laman tuwing binubuksan (naka-mount lang habang bukas) */}
        {props.open && <AddressEditForm {...props} saving={saving} setSaving={setSaving} />}
      </DialogContent>
    </Dialog>
  );
}

function AddressEditForm({
  onOpenChange, title, description, address, parts, allowText, required = true, onSave, saving, setSaving,
}: Props & { saving: boolean; setSaving: (v: boolean) => void }) {
  const [state, setState] = useState<AddressFormState>(() => {
    const s = initialAddressState(address, parts);
    return s.mode === "keep" ? { ...s, mode: "parts" } : s;
  });
  const [errors, setErrors] = useState<AddressErrors>({});
  const [message, setMessage] = useState<string | null>(null);

  async function save(ev: React.FormEvent) {
    ev.preventDefault();
    const local = validateAddressState(state);
    setErrors(local);
    setMessage(null);
    if (Object.keys(local).length > 0) return;
    setSaving(true);
    try {
      await onSave({ ...addressPayload(state), previous: state.current });
      setSaving(false);
      onOpenChange(false);
    } catch (err) {
      setSaving(false);
      const fe = addressErrorsOf(getFieldErrors(err));
      setErrors(fe);
      if (Object.keys(fe).length === 0) setMessage(getErrorMessage(err, "Couldn't save the address."));
    }
  }

  return (
    <form onSubmit={save} className="flex min-h-0 flex-1 flex-col" noValidate>
      <DialogHeader>
        <DialogTitle>{title}</DialogTitle>
        {description && <DialogDescription>{description}</DialogDescription>}
      </DialogHeader>
      <DialogBody className="flex flex-col gap-4">
        <AddressEditor idPrefix="address-dialog" state={state} onChange={setState} errors={errors}
          allowText={allowText} required={required} disabled={saving} />
        {message && <p role="alert" className="text-sm text-destructive">{message}</p>}
      </DialogBody>
      <DialogFooter>
        <Button type="button" variant="outline" disabled={saving} onClick={() => onOpenChange(false)}>Cancel</Button>
        <Button type="submit" disabled={saving}>{saving ? "Saving..." : "Save address"}</Button>
      </DialogFooter>
    </form>
  );
}
