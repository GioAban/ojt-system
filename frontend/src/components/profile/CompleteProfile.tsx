import { useState, type FormEvent, type ReactNode } from "react";
import { FEATURE_DBS, createDraftStore } from "@/offline/draftStore";
import { useFormDraft } from "@/offline/useFormDraft";
import { UserRoundCheck } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage, getFieldErrors } from "@/lib/errors";
import { CONTACT_SEPARATOR, checkContacts, contactsOf, joinContacts } from "@/lib/contactNumbers";
import { ContactNumbersEditor } from "@/components/students/ContactNumbersEditor";
import type { StudentProfile } from "@/types/studentProfile";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { useSafeLogout } from "@/hooks/useSafeLogout";
import { LogoutDialog } from "@/components/offline/LogoutDialog";
import { RequiredMark } from "@/components/ui/label";
import { AddressEditor } from "@/components/address/AddressEditor";
import {
  ADDRESS_ERROR_KEYS, type AddressErrors, addressErrorsOf, addressPayload, type AddressFormState, initialAddressState,
  isAddressState, validateAddressState,
} from "@/lib/address";

interface Form {
  /** Batch 16: mga numero sa iisang linya ("a / b"), opsyonal */
  contact: string;
  birthday: string;
  /** Batch 29: bahagi-bahaging address (ang lumang tinype mula sa coordinator ay iniiwan kapag hindi binago) */
  address: AddressFormState;
  parent: string;
  guardian: string;
}

type Errors = Partial<Record<keyof Form, string>> & AddressErrors;

/** yyyy-MM-dd ngayon (oras ng browser), pinakamataas na petsa ng birthday */
function todayIso() {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

/** Ang mga kahon ng contact number mula sa iisang linya ng form */
function boxes(line: string) {
  return line ? line.split(CONTACT_SEPARATOR) : [];
}

/** Parehong pagsusuri ng Students page; ang server pa rin ang huling nagpapasya */
function validate(f: Form): Errors {
  const e: Errors = {};
  const c = checkContacts(boxes(f.contact));
  if (c.tooMany) e.contact = c.tooMany;
  else if (Object.keys(c.errors).length > 0) e.contact = Object.values(c.errors)[0];
  if (!f.birthday) e.birthday = "Birthday is required.";
  else if (f.birthday < "1950-01-01" || f.birthday > todayIso()) e.birthday = "Birthday is out of range.";
  Object.assign(e, validateAddressState(f.address));
  if (!f.parent.trim()) e.parent = "Parent's name is required.";
  return e;
}

function Field({
  id,
  label,
  required,
  hint,
  error,
  children,
}: {
  id: keyof Form;
  label: string;
  required?: boolean;
  hint?: string;
  error?: string;
  children: ReactNode;
}) {
  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={`cp-${id}`} className="text-sm font-medium">
        {label}
        {required ? (
          <RequiredMark />
        ) : (
          <span className="font-normal text-muted-foreground"> (optional)</span>
        )}
      </label>
      {children}
      {error ? (
        <p id={`cp-${id}-error`} className="text-xs text-destructive">
          {error}
        </p>
      ) : (
        hint && <p className="text-xs text-muted-foreground">{hint}</p>
      )}
    </div>
  );
}

const profileDrafts = createDraftStore<Form>(FEATURE_DBS.profile);

/**
 * Isang beses na "Complete your profile" ng student na nag-register sa link.
 * Hinaharangan nito ang app hanggang ma-save. Student lang; hindi ito ipinapakita sa staff.
 */
export function CompleteProfile({ profile, onDone }: { profile: StudentProfile; onDone: () => void }) {
  // Binubura ang datos ng user sa device; nagtatanong muna kapag may hindi pa naipapadala
  const logout = useSafeLogout();
  const d = profile.details;
  const [form, setForm] = useState<Form>({
    contact: joinContacts(d ? contactsOf(d) : []) ?? "",
    birthday: d?.birthday ? d.birthday.slice(0, 10) : "",
    address: initialAddressState(d?.address, d?.addressParts),
    parent: d?.parent ?? "",
    guardian: d?.guardian ?? "",
  });
  const [errors, setErrors] = useState<Errors>({});
  const [formError, setFormError] = useState("");
  const [saving, setSaving] = useState(false);
  // Ang tinype ay itinatabi sa device hanggang ma-save (hal. naputol ang koneksyon)
  const draft = useFormDraft<Form>(
    profileDrafts,
    "complete-profile",
    { label: "Profile details (not saved)", link: "/student/home" },
    form,
    // Batch 29: ang lumang draft (tinype na address) ay hindi ginagamit para sa address
    (v) => setForm((f) => ({ ...f, ...v, address: isAddressState(v?.address) ? v.address : f.address })),
  );

  function set(key: Exclude<keyof Form, "address">, value: string) {
    setForm((f) => ({ ...f, [key]: value }));
    if (errors[key]) setErrors((e) => ({ ...e, [key]: undefined }));
  }

  function focusFirst(found: Errors) {
    const first = Object.keys(found)[0];
    if (!first) return;
    // Batch 29: ang mga error ng address ay nasa AddressFields (aria-invalid)
    if (first.startsWith("address")) document.querySelector<HTMLElement>('#cp-address [aria-invalid="true"]')?.focus();
    else document.getElementById(`cp-${first}`)?.focus();
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    setFormError("");
    const found = validate(form);
    setErrors(found);
    if (Object.keys(found).length > 0) {
      focusFirst(found);
      return;
    }
    setSaving(true);
    try {
      await api.put("/student/profile/complete", { ...form, ...addressPayload(form.address) });
      await draft.clear();
      onDone();
    } catch (err) {
      // Nananatili ang tinype; ipinapakita lang ang mali
      const fields = getFieldErrors(err) as Errors;
      setErrors(fields);
      if (Object.keys(fields).length === 0) setFormError(getErrorMessage(err, "Couldn't save your profile. Please try again."));
      focusFirst(fields);
    } finally {
      setSaving(false);
    }
  }

  const describe = (k: keyof Form) => (errors[k] ? { "aria-invalid": true, "aria-describedby": `cp-${k}-error` } : {});
  const name = `${profile.firstname}${d?.middleInitial ? ` ${d.middleInitial}.` : ""} ${profile.lastname}`;
  const summary: [string, string | null | undefined][] = [
    ["Student ID", profile.studentNumber],
    ["Course", d?.course],
    ["Subject code", d?.ojtSubjectCode],
    ["Year", d?.year],
    ["Email", profile.email],
  ];

  return (
    <main className="min-h-dvh bg-muted/30">
      <div className="mx-auto w-full max-w-lg px-4 pb-28 pt-6 sm:pb-10 sm:pt-10">
        <form noValidate onSubmit={submit} className="flex flex-col gap-5 rounded-2xl border bg-card p-4 shadow-sm sm:p-6">
          <div className="flex items-start gap-3">
            <div className="rounded-full bg-primary/10 p-2 text-primary">
              <UserRoundCheck className="h-6 w-6" />
            </div>
            <div>
              <h1 className="text-lg font-semibold">Complete your profile</h1>
              <p className="text-sm text-muted-foreground">
                Your coordinator verified your account. Fill this in once to start using the
                system. Fields with <span className="text-destructive">*</span> are required.
              </p>
            </div>
          </div>

          <div className="rounded-xl bg-muted/50 p-3 text-sm">
            <p className="font-semibold">{name}</p>
            <dl className="mt-1 grid grid-cols-2 gap-x-3 gap-y-1 text-xs">
              {summary.map(([label, value]) => (
                <div key={label} className="min-w-0">
                  <dt className="text-muted-foreground">{label}</dt>
                  <dd className="truncate font-medium">{value || "—"}</dd>
                </div>
              ))}
            </dl>
            <p className="mt-2 text-xs text-muted-foreground">Something wrong here? Ask your coordinator to fix it.</p>
          </div>

          <Field id="contact" label="Contact numbers" hint="Example: 0917 123 4567. You can add up to 5 numbers." error={errors.contact}>
            <ContactNumbersEditor id="cp-contact" value={boxes(form.contact)}
              onChange={(v) => set("contact", v.join(CONTACT_SEPARATOR))} />
          </Field>

          <Field id="birthday" label="Birthday" required error={errors.birthday}>
            <Input
              id="cp-birthday"
              type="date"
              min="1950-01-01"
              max={todayIso()}
              autoComplete="bday"
              value={form.birthday}
              onChange={(e) => set("birthday", e.target.value)}
              {...describe("birthday")}
            />
          </Field>

          <div id="cp-address">
            <AddressEditor idPrefix="cp-addr" label="Address" state={form.address} errors={addressErrorsOf(errors)}
              onChange={(next) => {
                setForm((f) => ({ ...f, address: next }));
                setErrors((e) => {
                  const n = { ...e };
                  ADDRESS_ERROR_KEYS.forEach((k) => delete n[k]);
                  return n;
                });
              }} />
          </div>

          <Field id="parent" label="Parent's name" required error={errors.parent}>
            <Input
              id="cp-parent"
              maxLength={255}
              autoCapitalize="words"
              value={form.parent}
              onChange={(e) => set("parent", e.target.value)}
              {...describe("parent")}
            />
          </Field>

          <Field id="guardian" label="Guardian's name" hint="If someone other than your parent takes care of you." error={errors.guardian}>
            <Input
              id="cp-guardian"
              maxLength={255}
              autoCapitalize="words"
              value={form.guardian}
              onChange={(e) => set("guardian", e.target.value)}
              {...describe("guardian")}
            />
          </Field>

          {formError && (
            <p role="alert" className="rounded-lg bg-destructive/10 p-3 text-sm text-destructive">
              {formError}
            </p>
          )}

          <div className="fixed inset-x-0 bottom-0 z-10 border-t bg-background/95 p-4 backdrop-blur sm:static sm:border-0 sm:bg-transparent sm:p-0">
            <div className="mx-auto max-w-lg">
              <Button type="submit" size="lg" disabled={saving} className="w-full">
                {saving ? "Saving..." : "Save and continue"}
              </Button>
            </div>
          </div>

          <button type="button" onClick={logout.request} className="text-center text-sm text-muted-foreground underline underline-offset-2">
            Log out
          </button>
        </form>
        <LogoutDialog pending={logout.pending} busy={logout.busy} onConfirm={logout.confirm} onCancel={logout.cancel} />
      </div>
    </main>
  );
}
