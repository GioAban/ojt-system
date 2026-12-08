import { useState, type FormEvent, type KeyboardEvent } from "react";
import { Pencil } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage, getFieldErrors } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { checkContacts } from "@/lib/contactNumbers";
import { collapse, validateStaffDetails, type StaffDetailsForm } from "@/lib/staffProfile";
import { ContactNumbersEditor } from "@/components/students/ContactNumbersEditor";
import { FormField } from "@/components/forms/FormField";
import { FEATURE_DBS, createDraftStore } from "@/offline/draftStore";
import { useFormDraft } from "@/offline/useFormDraft";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";

/** Ang mga nababago ng coordinator / director sa sarili nilang Profile */
export interface StaffDetails {
  fullname: string;
  contacts: string[];
  /** Coordinator lang (walang position ang director) */
  position?: string | null;
}

type Form = StaffDetailsForm;
type Errors = Partial<Record<keyof Form, string>>;

// Parehong store ng draft ng Profile ng student (bawat may-ari ay hiwalay)
const drafts = createDraftStore<Form>(FEATURE_DBS.profile);

interface Props<T extends StaffDetails> {
  /** Hal. "/coordinator/profile/details" */
  endpoint: string;
  details: T;
  withPosition: boolean;
  /** Director: iisang column ang mga numero */
  director?: boolean;
  nameHint: string;
  onSaved: (next: T) => void;
}

/**
 * Batch 27: "Your details" sa Profile ng coordinator at director. Kapareho ng ProfileSection ng student: view →
 * Edit → Save changes / Cancel, mali sa ilalim ng field, toast, at draft sa device hanggang ma-save.
 * Enter = save, Esc = cancel.
 */
export function StaffDetailsSection<T extends StaffDetails>({ endpoint, details, withPosition, director = false, nameHint, onSaved }: Props<T>) {
  const initial = (): Form => ({
    fullname: details.fullname ?? "",
    contacts: details.contacts ?? [],
    position: details.position ?? "",
  });
  const [editing, setEditing] = useState(false);
  const [form, setForm] = useState<Form>(initial);
  const [errors, setErrors] = useState<Errors>({});
  const [formError, setFormError] = useState("");
  const [saving, setSaving] = useState(false);
  const draft = useFormDraft<Form>(
    drafts,
    `staff-profile:${director ? "director" : "coordinator"}`,
    { label: "Profile: Your details (not saved)", link: "/profile" },
    form,
    (v) => {
      setForm(v);
      setEditing(true);
    },
  );

  function set<K extends keyof Form>(key: K, value: Form[K]) {
    setForm((f) => ({ ...f, [key]: value }));
    if (errors[key]) setErrors((e) => ({ ...e, [key]: undefined }));
  }

  async function cancel() {
    setForm(initial());
    setErrors({});
    setFormError("");
    setEditing(false);
    await draft.clear();
  }

  function onKeyDown(e: KeyboardEvent) {
    if (e.key === "Escape" && !saving) {
      e.preventDefault();
      void cancel();
    }
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    setFormError("");
    const found = validateStaffDetails(form, withPosition, director);
    setErrors(found);
    const first = Object.keys(found)[0];
    if (first) {
      document.getElementById(`sp-${first}`)?.focus();
      return;
    }
    if (typeof navigator !== "undefined" && navigator.onLine === false) {
      setFormError("You're offline. Your changes are kept on this device; save when you're back online.");
      return;
    }
    const body: Record<string, unknown> = {
      fullname: collapse(form.fullname),
      contacts: checkContacts(form.contacts).values,
    };
    if (withPosition) body.position = collapse(form.position);
    setSaving(true);
    try {
      const res = await api.put<T>(endpoint, body);
      await draft.clear();
      setEditing(false);
      notify.success("Your details saved.");
      onSaved(res.data);
    } catch (err) {
      const fe = getFieldErrors(err) as Errors;
      setErrors(fe);
      if (Object.keys(fe).length === 0) setFormError(getErrorMessage(err, "Couldn't save. Please try again."));
    } finally {
      setSaving(false);
    }
  }

  const describe = (key: keyof Errors) =>
    errors[key] ? { "aria-invalid": true, "aria-describedby": `sp-${key}-error` } : {};

  return (
    <Card id="details" className="scroll-mt-20">
      <CardHeader className="flex flex-row items-start justify-between gap-2">
        <div className="min-w-0">
          <CardTitle className="text-base">Your details</CardTitle>
          <p className="mt-1 text-xs text-muted-foreground">You can change these yourself.</p>
        </div>
        {!editing && (
          <Button type="button" variant="outline" size="sm" onClick={() => setEditing(true)} aria-label="Edit your details">
            <Pencil className="h-3.5 w-3.5" /> Edit
          </Button>
        )}
      </CardHeader>
      <CardContent>
        {!editing ? (
          <dl className="grid gap-3 sm:grid-cols-2">
            <div className="min-w-0">
              <dt className="text-xs text-muted-foreground">Full name</dt>
              <dd className="break-words text-sm font-medium">{details.fullname}</dd>
            </div>
            {withPosition && (
              <div className="min-w-0">
                <dt className="text-xs text-muted-foreground">Position / office</dt>
                <dd className="break-words text-sm font-medium">
                  {details.position || <span className="font-normal text-muted-foreground">—</span>}
                </dd>
              </div>
            )}
            <div className="min-w-0 sm:col-span-2">
              <dt className="text-xs text-muted-foreground">Contact numbers</dt>
              <dd className="break-words text-sm font-medium">
                {details.contacts.length === 0 ? <span className="font-normal text-muted-foreground">—</span>
                  : details.contacts.map((n, i, all) => (
                    <span key={i} className="block">
                      {n}
                      {i === 0 && all.length > 1 && <span className="font-normal text-muted-foreground"> (primary)</span>}
                    </span>
                  ))}
              </dd>
            </div>
          </dl>
        ) : (
          <form noValidate onSubmit={(e) => void submit(e)} onKeyDown={onKeyDown} className="flex flex-col gap-4">
            {draft.restored && (
              <p className="rounded-lg bg-muted/60 p-2 text-xs text-muted-foreground">
                We kept what you typed earlier on this device. Save it or cancel.
              </p>
            )}
            <div className="grid gap-4 sm:grid-cols-2">
              <FormField id="sp-fullname" label="Full name" required error={errors.fullname} hint={nameHint}>
                <Input id="sp-fullname" autoComplete="name" maxLength={120} value={form.fullname}
                  onChange={(e) => set("fullname", e.target.value)} {...describe("fullname")} />
              </FormField>
              {withPosition && (
                <FormField id="sp-position" label="Position / office" error={errors.position}
                  hint="For example: OJT Coordinator, CITE Office. Shown on this page only.">
                  <Input id="sp-position" autoComplete="organization-title" maxLength={120} value={form.position}
                    onChange={(e) => set("position", e.target.value)} {...describe("position")} />
                </FormField>
              )}
              <div className="flex min-w-0 flex-col gap-1.5 sm:col-span-2">
                <label htmlFor="sp-contacts" className="text-sm font-medium">
                  Contact numbers<span className="font-normal text-muted-foreground"> (optional)</span>
                </label>
                <ContactNumbersEditor id="sp-contacts" value={form.contacts} error={errors.contacts}
                  onChange={(next) => set("contacts", next)} />
                {!errors.contacts && (
                  <p className="text-xs text-muted-foreground">
                    Example: 0917 123 4567. Up to 5 numbers; the first one is your primary number. Shown on this page only.
                  </p>
                )}
              </div>
            </div>
            {formError && <p role="alert" className="rounded-lg bg-destructive/10 p-3 text-sm text-destructive">{formError}</p>}
            <div className="flex justify-end gap-2">
              <Button type="button" variant="ghost" onClick={() => void cancel()} disabled={saving}>Cancel</Button>
              <Button type="submit" disabled={saving}>{saving ? "Saving..." : "Save changes"}</Button>
            </div>
          </form>
        )}
      </CardContent>
    </Card>
  );
}
