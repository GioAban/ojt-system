import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { FormField } from "@/components/forms/FormField";
import { AddressFields } from "@/components/address/AddressFields";
import { UpdateAddressNudge } from "@/components/address/UpdateAddressNudge";
import { ADDRESS_MAX, type AddressErrors, type AddressFormState, EMPTY_ADDRESS } from "@/lib/address";

/**
 * Batch 29: ang address sa isang form.
 * - Lumang tinype na address: ipinapakita ito kasama ang "Update address" (hindi pinipilit). Kapag hindi pinindot,
 *   hindi ginagalaw ang address at nase-save ang ibang field.
 * - "Update address": ang bahagi-bahaging form, walang laman, at nasa itaas ang lumang teksto bilang gabay.
 * - allowText (coordinator lang, Q5): "Type the full address instead".
 */
export function AddressEditor({
  idPrefix,
  label = "Address",
  required = true,
  state,
  onChange,
  errors,
  allowText,
  disabled,
}: {
  idPrefix: string;
  label?: string;
  required?: boolean;
  state: AddressFormState;
  onChange: (next: AddressFormState) => void;
  errors?: AddressErrors;
  allowText?: boolean;
  disabled?: boolean;
}) {
  const e = errors ?? {};
  const heading = (
    <p className="text-sm font-medium">
      {label}
      {required ? <span className="text-destructive"> *</span> : <span className="font-normal text-muted-foreground"> (optional)</span>}
    </p>
  );

  if (state.mode === "keep") {
    return (
      <div className="flex flex-col gap-1.5" data-testid="address-keep">
        {heading}
        <p className="rounded-md border bg-muted/30 px-3 py-2 text-sm break-words">{state.current}</p>
        <UpdateAddressNudge
          onUpdate={disabled ? undefined : () => onChange({ ...state, mode: "parts", draft: { ...EMPTY_ADDRESS } })}
        />
      </div>
    );
  }

  const oldText = state.current && (
    <p className="text-xs text-muted-foreground break-words">
      Saved now: <span className="text-foreground">{state.current}</span>
    </p>
  );

  if (state.mode === "text") {
    return (
      <div className="flex flex-col gap-2">
        <FormField id={`${idPrefix}-text`} label={label} required={required} error={e.address}
          hint="Use this only when the address can't be chosen from the lists (for example, an address abroad).">
          <Textarea
            id={`${idPrefix}-text`}
            value={state.text}
            maxLength={ADDRESS_MAX}
            rows={3}
            disabled={disabled}
            aria-invalid={!!e.address || undefined}
            onChange={(ev) => onChange({ ...state, text: ev.target.value })}
          />
        </FormField>
        <Button type="button" variant="link" size="sm" className="h-auto self-start p-0" disabled={disabled}
          onClick={() => onChange({ ...state, mode: "parts" })}>
          Choose from the lists instead
        </Button>
      </div>
    );
  }

  return (
    <fieldset className="flex flex-col gap-3" disabled={disabled}>
      <legend className="mb-1">{heading}</legend>
      {oldText}
      <AddressFields idPrefix={idPrefix} value={state.draft} errors={e} disabled={disabled}
        onChange={(draft) => onChange({ ...state, draft })} />
      <div className="flex flex-wrap gap-x-4 gap-y-1">
        {state.current && !state.draft.cityCode && (
          <Button type="button" variant="link" size="sm" className="h-auto p-0" onClick={() => onChange({ ...state, mode: "keep" })}>
            Keep the saved address
          </Button>
        )}
        {allowText && (
          <Button type="button" variant="link" size="sm" className="h-auto p-0"
            onClick={() => onChange({ ...state, mode: "text", text: state.text || state.current })}>
            Type the full address instead
          </Button>
        )}
      </div>
    </fieldset>
  );
}
