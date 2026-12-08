import { useState, type FormEvent } from "react";
import { Pencil } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage, getFieldErrors } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { courseCodeError } from "@/lib/students";
import { CONTACT_SEPARATOR, checkContacts, contactsOf, joinContacts } from "@/lib/contactNumbers";
import { ContactNumbersEditor } from "@/components/students/ContactNumbersEditor";
import { cn } from "@/lib/utils";
import { FEATURE_DBS, createDraftStore } from "@/offline/draftStore";
import { useFormDraft } from "@/offline/useFormDraft";
import type { StudentProfile } from "@/types/studentProfile";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { RequiredMark } from "@/components/ui/label";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { Textarea } from "@/components/ui/textarea";

export type ProfileFieldKey =
  | "firstname" | "lastname" | "middleInitial" | "gender" | "birthday" | "year"
  | "course" | "contact" | "contacts" | "address" | "parent" | "guardian";

export interface ProfileField {
  key: ProfileFieldKey;
  label: string;
  /** contacts: Batch 16, hanggang 5 numero (ang una ang pangunahin) */
  kind?: "text" | "select" | "date" | "textarea" | "contacts";
  options?: readonly string[];
  required?: boolean;
  maxLength?: number;
  hint?: string;
  autoComplete?: string;
  wide?: boolean;
}

/** Ang contacts ay iisang linya rito ("a / b"); listahan ang ipinapadala sa server */
type Values = Partial<Record<ProfileFieldKey, string>>;

function boxes(line: string) {
  return line ? line.split(CONTACT_SEPARATOR) : [];
}

const drafts = createDraftStore<Values>(FEATURE_DBS.profile);

function todayIso() {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

/** Parehong pagsusuri ng server (StudentProfileService); ang server pa rin ang huling nagpapasya */
function validate(fields: ProfileField[], v: Values) {
  const e: Values = {};
  for (const f of fields) {
    const value = (v[f.key] ?? "").trim();
    if (f.required && !value) {
      e[f.key] = `${f.label} is required.`;
      continue;
    }
    if (f.maxLength && value.length > f.maxLength) e[f.key] = `${f.label} is too long (max ${f.maxLength} characters).`;
    if (f.kind === "contacts") {
      const c = checkContacts(boxes(v[f.key] ?? ""));
      const problem = c.tooMany ?? Object.values(c.errors)[0];
      if (problem) e[f.key] = problem;
    }
    if (f.key === "course" && value) {
      const problem = courseCodeError(value);
      if (problem) e.course = problem;
    }
    if (f.key === "birthday" && value && (value < "1950-01-01" || value > todayIso())) e.birthday = "Birthday is out of range.";
  }
  return e;
}

/** Ang kasalukuyang halaga ng isang field mula sa profile */
function profileValue(p: StudentProfile, key: ProfileFieldKey): string {
  const d = p.details;
  switch (key) {
    case "firstname": return p.firstname ?? "";
    case "lastname": return p.lastname ?? "";
    case "birthday": return d?.birthday ? d.birthday.slice(0, 10) : "";
    case "contacts": return d ? joinContacts(contactsOf(d)) ?? "" : "";
    default: return (d?.[key] as string | null | undefined) ?? "";
  }
}

interface Props {
  id: string;
  title: string;
  description?: string;
  fields: ProfileField[];
  profile: StudentProfile;
  onSaved: (profile: StudentProfile) => void;
  footer?: React.ReactNode;
}

/**
 * Isang bahagi ng Profile na may sariling Edit / Save. Ang tinatype ay itinatabi sa device hanggang ma-save
 * (offline o naputol ang koneksyon), gaya ng Complete your profile.
 */
export function ProfileSection({ id, title, description, fields, profile, onSaved, footer }: Props) {
  const initial = (): Values => Object.fromEntries(fields.map((f) => [f.key, profileValue(profile, f.key)]));
  const [editing, setEditing] = useState(false);
  const [form, setForm] = useState<Values>(initial);
  const [errors, setErrors] = useState<Values>({});
  const [formError, setFormError] = useState("");
  const [saving, setSaving] = useState(false);
  const draft = useFormDraft<Values>(
    drafts,
    `profile-edit:${id}`,
    { label: `Profile: ${title} (not saved)`, link: "/profile" },
    form,
    (v) => {
      setForm(v);
      setEditing(true);
    },
  );

  function set(key: ProfileFieldKey, value: string) {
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

  async function submit(e: FormEvent) {
    e.preventDefault();
    setFormError("");
    const found = validate(fields, form);
    setErrors(found);
    const first = Object.keys(found)[0];
    if (first) {
      document.getElementById(`pf-${id}-${first}`)?.focus();
      return;
    }
    if (typeof navigator !== "undefined" && navigator.onLine === false) {
      setFormError("You're offline. Your changes are kept on this device; save when you're back online.");
      return;
    }
    // Ang binago lang ang ipinapadala (ang mga contact number ay listahan, sa ayos)
    const body: Record<string, string | string[]> = {};
    for (const f of fields) {
      const value = form[f.key] ?? "";
      if (f.kind === "contacts") {
        const list = checkContacts(boxes(value)).values;
        if ((joinContacts(list) ?? "") !== profileValue(profile, f.key)) body[f.key] = list;
      } else if (value.trim() !== profileValue(profile, f.key).trim()) body[f.key] = value;
    }
    if (Object.keys(body).length === 0) {
      await cancel();
      return;
    }
    setSaving(true);
    try {
      const res = await api.patch<StudentProfile>("/student/profile", body);
      await draft.clear();
      setEditing(false);
      notify.success(`${title} saved.`);
      onSaved(res.data);
    } catch (err) {
      const fieldErrors = getFieldErrors(err) as Values;
      // Ang mali ng "contact" (iisang numero) ay ipinapakita sa kahon ng mga numero
      if (fieldErrors.contact && fields.some((f) => f.key === "contacts")) fieldErrors.contacts = fieldErrors.contact;
      setErrors(fieldErrors);
      if (Object.keys(fieldErrors).length === 0) setFormError(getErrorMessage(err, "Couldn't save. Please try again."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Card id={id} className="scroll-mt-20">
      <CardHeader className="flex flex-row items-start justify-between gap-2">
        <div className="min-w-0">
          <CardTitle className="text-base">{title}</CardTitle>
          {description && <p className="mt-1 text-xs text-muted-foreground">{description}</p>}
        </div>
        {!editing && (
          <Button type="button" variant="outline" size="sm" onClick={() => setEditing(true)} aria-label={`Edit ${title}`}>
            <Pencil className="h-3.5 w-3.5" /> Edit
          </Button>
        )}
      </CardHeader>
      <CardContent>
        {!editing ? (
          <dl className="grid gap-3 sm:grid-cols-2">
            {fields.map((f) => {
              const v = profileValue(profile, f.key);
              return (
                <div key={f.key} className={cn("min-w-0", f.wide && "sm:col-span-2")}>
                  <dt className="text-xs text-muted-foreground">{f.label}</dt>
                  <dd className="break-words text-sm font-medium">
                    {!v ? <span className="font-normal text-muted-foreground">—</span>
                      : f.kind === "contacts" ? boxes(v).map((n, i, all) => (
                        <span key={i} className="block">
                          {n}
                          {i === 0 && all.length > 1 && <span className="font-normal text-muted-foreground"> (primary)</span>}
                        </span>
                      )) : v}
                  </dd>
                </div>
              );
            })}
          </dl>
        ) : (
          <form noValidate onSubmit={submit} className="flex flex-col gap-4">
            {draft.restored && (
              <p className="rounded-lg bg-muted/60 p-2 text-xs text-muted-foreground">
                We kept what you typed earlier on this device. Save it or cancel.
              </p>
            )}
            <div className="grid gap-4 sm:grid-cols-2">
              {fields.map((f) => {
                const fid = `pf-${id}-${f.key}`;
                const err = errors[f.key];
                const aria = err ? { "aria-invalid": true, "aria-describedby": `${fid}-error` } : {};
                const value = form[f.key] ?? "";
                return (
                  <div key={f.key} className={cn("flex min-w-0 flex-col gap-1.5", f.wide && "sm:col-span-2")}>
                    <label htmlFor={fid} className="text-sm font-medium">
                      {f.label}
                      {f.required ? <RequiredMark /> : <span className="font-normal text-muted-foreground"> (optional)</span>}
                    </label>
                    {f.kind === "select" ? (
                      <NativeSelect id={fid} value={value} onChange={(e) => set(f.key, e.target.value)} {...aria}>
                        {!f.required && <NativeSelectOption value="">Not set</NativeSelectOption>}
                        {f.required && !value && <NativeSelectOption value="">Choose…</NativeSelectOption>}
                        {(f.options ?? []).map((o) => (
                          <NativeSelectOption key={o} value={o}>{o}</NativeSelectOption>
                        ))}
                      </NativeSelect>
                    ) : f.kind === "contacts" ? (
                      <ContactNumbersEditor id={fid} value={boxes(value)} error={err}
                        onChange={(next) => set(f.key, next.join(CONTACT_SEPARATOR))} />
                    ) : f.kind === "textarea" ? (
                      <Textarea id={fid} rows={2} maxLength={f.maxLength} autoComplete={f.autoComplete} value={value}
                        onChange={(e) => set(f.key, e.target.value)} {...aria} />
                    ) : (
                      <Input id={fid} type={f.kind === "date" ? "date" : "text"} maxLength={f.maxLength}
                        min={f.kind === "date" ? "1950-01-01" : undefined} max={f.kind === "date" ? todayIso() : undefined}
                        autoComplete={f.autoComplete} value={value} onChange={(e) => set(f.key, e.target.value)} {...aria} />
                    )}
                    {err && f.kind === "contacts" ? null : err ? (
                      <p id={`${fid}-error`} className="text-xs text-destructive">{err}</p>
                    ) : (
                      f.hint && <p className="text-xs text-muted-foreground">{f.hint}</p>
                    )}
                  </div>
                );
              })}
            </div>
            {formError && <p role="alert" className="rounded-lg bg-destructive/10 p-3 text-sm text-destructive">{formError}</p>}
            <div className="flex justify-end gap-2">
              <Button type="button" variant="ghost" onClick={() => void cancel()} disabled={saving}>Cancel</Button>
              <Button type="submit" disabled={saving}>{saving ? "Saving..." : "Save"}</Button>
            </div>
          </form>
        )}
        {/* Batch 29: hal. ang address (may sariling form) */}
        {footer && <div className="mt-4 border-t pt-4">{footer}</div>}
      </CardContent>
    </Card>
  );
}
