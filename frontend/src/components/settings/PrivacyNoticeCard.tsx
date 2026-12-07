import { useCallback, useEffect, useMemo, useState, type FormEvent } from "react";
import { Info, ShieldCheck } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage, getFieldErrors } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { formatDateTime } from "@/lib/dates";
import { resetPrivacyInfo, type PrivacyContact } from "@/lib/privacy";
import { contactFromForm, PRIVACY_LIMITS, validatePrivacyForm, type PrivacyForm } from "@/lib/privacyContact";
import { useConnection } from "@/offline/connection";
import { PrivacyContactSection } from "@/components/privacy/PrivacyContactSection";
import { FormField } from "@/components/forms/FormField";
import { ConfirmDialog } from "@/components/ConfirmDialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";

interface HistoryItem {
  action: "SAVED" | "CONTACT_CLEARED";
  changedBy: string;
  changedAt: string;
}

interface AdminView {
  contact: PrivacyContact | null;
  retention: string;
  defaultRetention: string;
  retentionIsDefault: boolean;
  changedBy: string | null;
  changedAt: string | null;
  history: HistoryItem[];
}

const URL = "/director/settings/privacy";

type Errors = Partial<Record<keyof PrivacyForm, string>>;

function formOf(v: AdminView): PrivacyForm {
  return {
    name: v.contact?.name ?? "",
    position: v.contact?.position ?? "",
    email: v.contact?.email ?? "",
    phone: v.contact?.phone ?? "",
    retention: v.retentionIsDefault ? "" : v.retention,
  };
}

const FIELDS: { key: keyof Omit<PrivacyForm, "retention">; label: string; type: string; autoComplete: string; hint?: string }[] = [
  { key: "name", label: "Contact name", type: "text", autoComplete: "off", hint: "A person, or leave empty and use an office below." },
  { key: "position", label: "Position / office", type: "text", autoComplete: "off", hint: "Example: Records Office, Urdaneta City University" },
  { key: "email", label: "Email", type: "email", autoComplete: "off" },
  { key: "phone", label: "Phone", type: "tel", autoComplete: "off" },
];

/**
 * Batch 23: Settings → Privacy notice ng director. Kung sino ang kokontakin ng students tungkol sa kanilang datos at
 * gaano katagal itinatago ang records. May preview (parehong component ng notice), Clear contact, at talaan.
 */
export function PrivacyNoticeCard() {
  const [view, setView] = useState<AdminView | null>(null);
  const [form, setForm] = useState<PrivacyForm | null>(null);
  const [errors, setErrors] = useState<Errors>({});
  const [loadError, setLoadError] = useState("");
  const [saveError, setSaveError] = useState("");
  const [saving, setSaving] = useState(false);
  const [confirmClear, setConfirmClear] = useState(false);
  const { online } = useConnection();

  const apply = useCallback((v: AdminView) => {
    setView(v);
    setForm(formOf(v));
    setErrors({});
    setSaveError("");
  }, []);

  const load = useCallback(() => {
    api
      .get<AdminView>(URL)
      .then((res) => apply(res.data))
      .catch((err) => setLoadError(getErrorMessage(err, "Couldn't load the privacy settings. Try again.")));
  }, [apply]);

  useEffect(() => {
    load();
  }, [load]);

  const dirty = useMemo(() => {
    if (!view || !form) return false;
    const a = formOf(view);
    return (Object.keys(a) as (keyof PrivacyForm)[]).some((k) => a[k].trim() !== form[k].trim());
  }, [view, form]);

  function set(k: keyof PrivacyForm, v: string) {
    setForm((f) => (f ? { ...f, [k]: v } : f));
    setErrors((e) => ({ ...e, [k]: undefined }));
  }

  function afterChange(v: AdminView, message: string) {
    apply(v);
    // Ang notice sa device na ito ay kukunin ulit (pareho agad ang /privacy at ang preview)
    resetPrivacyInfo();
    notify.success(message);
  }

  async function save(e: FormEvent) {
    e.preventDefault();
    if (!form) return;
    const found = validatePrivacyForm(form);
    if (Object.keys(found).length > 0) {
      setErrors(found);
      return;
    }
    setSaving(true);
    setSaveError("");
    try {
      const res = await api.put<AdminView>(URL, form);
      afterChange(res.data, res.data.contact ? "Saved. The Privacy Notice now shows this contact." : "Saved.");
    } catch (err) {
      const fe = getFieldErrors(err) as Errors;
      if (Object.keys(fe).length > 0) setErrors(fe);
      else setSaveError(getErrorMessage(err, "Couldn't save. Try again."));
    } finally {
      setSaving(false);
    }
  }

  async function clear() {
    setSaving(true);
    try {
      const res = await api.post<AdminView>(`${URL}/clear-contact`);
      setConfirmClear(false);
      afterChange(res.data, "Contact removed. The notice now tells students to contact their coordinator.");
    } catch (err) {
      setSaveError(getErrorMessage(err, "Couldn't remove the contact. Try again."));
      setConfirmClear(false);
    } finally {
      setSaving(false);
    }
  }

  const preview = form ? contactFromForm(form) : null;
  const previewRetention = form?.retention.trim() || view?.defaultRetention || "";

  return (
    <section className="mt-6 max-w-2xl rounded-xl border bg-card" aria-labelledby="privacy-title">
      <div className="flex items-start gap-3 border-b px-4 py-3 sm:px-5">
        <ShieldCheck className="mt-0.5 hidden h-5 w-5 shrink-0 text-primary sm:block" aria-hidden />
        <div className="min-w-0">
          <h2 id="privacy-title" className="text-base font-semibold">Privacy notice</h2>
          <p className="text-sm text-muted-foreground">
            Who students contact about their data, and how long records are kept. Anyone can read this on the{" "}
            <a href="/privacy" target="_blank" rel="noreferrer" className="text-primary underline underline-offset-2">
              Privacy Notice
            </a>
            .
          </p>
        </div>
      </div>

      {!view && !loadError && (
        <div className="flex flex-col gap-3 px-4 py-4 sm:px-5">
          <Skeleton className="h-10 w-full" />
          <Skeleton className="h-10 w-full" />
          <Skeleton className="h-24 w-full" />
        </div>
      )}

      {!view && loadError && (
        <div className="flex flex-col items-start gap-2 px-4 py-4 text-sm sm:px-5">
          <p role="alert" className="text-destructive">{loadError}</p>
          <Button variant="outline" onClick={() => { setLoadError(""); load(); }}>Try again</Button>
        </div>
      )}

      {view && form && (
        <form onSubmit={save} noValidate className="flex flex-col gap-5 px-4 py-4 sm:px-5">
          {!view.contact && (
            <p className="flex items-start gap-2 rounded-lg border bg-muted/50 px-3 py-2 text-sm">
              <Info className="mt-0.5 h-4 w-4 shrink-0 text-muted-foreground" aria-hidden />
              No contact set. The notice tells students to contact their coordinator.
            </p>
          )}

          <fieldset className="flex flex-col gap-3">
            <legend className="mb-2 text-sm font-semibold">Questions or requests about your data</legend>
            <div className="grid gap-3 sm:grid-cols-2">
              {FIELDS.map((f) => (
                <FormField key={f.key} id={`privacy-${f.key}`} label={f.label} error={errors[f.key]}
                  required={f.key === "email" && Boolean(form.name.trim() || form.position.trim() || form.phone.trim())}
                  hint={f.key === "email" ? "Needed if you fill in anything here." : f.hint}>
                  <Input id={`privacy-${f.key}`} type={f.type} autoComplete={f.autoComplete}
                    inputMode={f.key === "email" ? "email" : f.key === "phone" ? "tel" : undefined}
                    maxLength={PRIVACY_LIMITS[f.key] + 20} value={form[f.key]}
                    onChange={(e) => set(f.key, e.target.value)}
                    aria-invalid={errors[f.key] ? true : undefined}
                    aria-describedby={errors[f.key] ? `privacy-${f.key}-error` : undefined} />
                </FormField>
              ))}
            </div>
          </fieldset>

          <fieldset className="flex flex-col gap-2">
            <legend className="mb-2 text-sm font-semibold">How long records are kept</legend>
            <FormField id="privacy-retention" label="We keep your records for …" error={errors.retention}
              hint={<>Leave empty to use: “{view.defaultRetention}”.</>}>
              <Input id="privacy-retention" value={form.retention} maxLength={PRIVACY_LIMITS.retention + 20}
                placeholder={view.defaultRetention} onChange={(e) => set("retention", e.target.value)}
                aria-invalid={errors.retention ? true : undefined}
                aria-describedby={errors.retention ? "privacy-retention-error" : undefined} />
            </FormField>
          </fieldset>

          <div className="flex flex-col gap-2">
            <p className="text-sm font-semibold">Preview (what students see)</p>
            <div className="flex flex-col gap-4 rounded-lg border border-dashed p-3 sm:p-4" aria-label="Preview">
              <section className="flex flex-col gap-2">
                <h3 className="text-base font-semibold">How long we keep it</h3>
                <p className="text-sm leading-relaxed text-muted-foreground">
                  We keep your records for{" "}
                  <span className="font-medium break-words text-foreground">{previewRetention}</span>. After that, we
                  delete or anonymize them, unless the law requires us to keep them longer.
                </p>
              </section>
              <PrivacyContactSection contact={preview} />
            </div>
          </div>

          {saveError && <p role="alert" className="rounded-lg bg-destructive/10 p-3 text-sm text-destructive">{saveError}</p>}
          {!online && <p className="text-sm text-muted-foreground">You're offline. You can save when you're back online.</p>}

          <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
            <Button type="submit" disabled={saving || !dirty || !online} className="w-full sm:w-auto">
              {saving ? "Saving..." : "Save"}
            </Button>
            <Button type="button" variant="outline" disabled={saving || !view.contact || !online}
              className="w-full sm:w-auto" onClick={() => setConfirmClear(true)}>
              Clear contact
            </Button>
          </div>

          {view.changedAt && (
            <p className="text-xs text-muted-foreground">
              Last changed {formatDateTime(view.changedAt)} by {view.changedBy}
            </p>
          )}

          {view.history.length > 0 && (
            <details className="text-sm">
              <summary className="cursor-pointer text-muted-foreground">Change history ({view.history.length})</summary>
              <ul className="mt-2 flex flex-col gap-1">
                {view.history.map((h, i) => (
                  <li key={i} className="text-xs text-muted-foreground">
                    {formatDateTime(h.changedAt)} · {h.changedBy} ·{" "}
                    {h.action === "CONTACT_CLEARED" ? "Removed the contact" : "Saved"}
                  </li>
                ))}
              </ul>
            </details>
          )}
        </form>
      )}

      <ConfirmDialog
        open={confirmClear}
        title="Remove the privacy contact?"
        description="The notice will tell students to contact their coordinator. The text about how long records are kept stays."
        confirmLabel="Remove contact"
        loading={saving}
        onConfirm={() => void clear()}
        onCancel={() => setConfirmClear(false)}
      />
    </section>
  );
}
