import { AddressEditor } from "@/components/address/AddressEditor";
import { ADDRESS_ERROR_KEYS, addressErrorsOf, addressPayload, type AddressFormState, initialAddressState, validateAddressState } from "@/lib/address";
import { useEffect, useRef, useState, type FormEvent, type ReactNode } from "react";
import { Archive, ChevronDown, Info, Loader2, Plus, Trash2 } from "lucide-react";
import api from "@/lib/api";
import {
  CONTACT_HINT, CONTACT_MAX, NATURE_OTHER_LABEL, NATURE_OTHER_MAX, cleanSupervisorText, companyContactError,
  NATURE_NOT_SPECIFIED, isOtherNature, natureOtherError, validateSupervisor, validateSupervisorRequired,
  type SupervisorErrors, type SupervisorValue,
} from "@/lib/company";
import {
  ARCHIVE_DEPARTMENT_BLOCKED, COMPANY_APPROVAL_HINT, COMPANY_APPROVED, FILES_AT_ONCE, KEEP_ONE_ACTIVE,
  blankDepartment, departmentFrom, departmentsPayload, editableDepartments, hasActiveDepartments, moaErrors,
  moveQuestion, naFrom, naHasMoa, type EditDepartment, type EditNa,
} from "@/lib/companyEdit";
import { ARCHIVED_COORDINATOR, ARCHIVED_TITLE } from "@/lib/archivedSemester";
import { moaInfo } from "@/lib/moa";
import { getErrorMessage, getFieldErrors } from "@/lib/errors";
import { cn } from "@/lib/utils";
import { useIsMobile } from "@/hooks/use-mobile";
import { useConnection } from "@/offline/connection";
import type { CompanyItem, MoaFileItem, NatureItem } from "@/types/company";
import { Field } from "@/components/companies/parts";
import { SupervisorFields } from "@/components/companies/SupervisorFields";
import { MoaFilesPanel } from "@/components/companies/edit/MoaFilesPanel";
import { MoaBadge } from "@/components/moa/MoaBadge";
import { SkillsInput } from "@/components/skills/SkillsInput";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import {
  Dialog, DialogBody, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Sheet, SheetContent, SheetDescription, SheetFooter, SheetHeader, SheetTitle } from "@/components/ui/sheet";

interface CompanyFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  company: CompanyItem | null; // null = add
  natures: NatureItem[];
  semesterId: number;
  semesterName: string;
  onSaved: (message: string) => void;
  /** Batch 37 (Q8): bukas sa department na ito (mula sa "Edit department") */
  focusDepartmentId?: number | null;
  /** Batch 37: naka-archive ang semester (tingin lang) */
  readOnly?: boolean;
  /** Batch 37: ang babala ng MOA at ang petsa ngayon (para sa MOA state) */
  moaWarningDays?: number;
  today?: string;
  /** Batch 37: Archive/Restore ng company (ang dating tanong at tuntunin ng pahina) */
  onArchiveCompany?: (company: CompanyItem) => void;
  /** Batch 37: nag-upload o nagbura ng file (agad, hindi sa Save): i-refresh ang listahan */
  onFilesChanged?: () => void;
}

const SLOTS_ERROR = "Slots must be a number from 1 to 500.";
const NA_SLOTS_ERROR = "Slots must be a number from 1 to 500, or blank for no slots yet.";
const validSlots = (v: string) => /^\d+$/.test(v.trim()) && Number(v) >= 1 && Number(v) <= 500;
const isPlaceholderName = (name: string) => !name.trim() || name.trim().toUpperCase() === "N/A";

/** Mga field ng supervisor sa error ng server: supervisorName -> name, atbp. */
const SUP_FIELDS: Record<keyof SupervisorValue, string> = {
  name: "Name", position: "Position", contact: "ContactNumber", email: "Email",
};
const supErrorsAt = (errors: Record<string, string>, prefix: string): SupervisorErrors => ({
  name: errors[`${prefix}Name`],
  position: errors[`${prefix}Position`],
  contact: errors[`${prefix}ContactNumber`],
  email: errors[`${prefix}Email`],
});

function SectionTitle({ title, hint }: { title: string; hint?: string }) {
  return (
    <div className="flex flex-col gap-1">
      <h3 className="text-base font-semibold">{title}</h3>
      {hint && <p className="text-xs text-muted-foreground">{hint}</p>}
    </div>
  );
}

/** Desktop: dialog; phone: bottom sheet na may nakapirming Save sa ibaba */
function Shell({ mobile, open, onOpenChange, title, description, footer, children, onSubmit }: {
  mobile: boolean; open: boolean; onOpenChange: (o: boolean) => void; title: string; description: ReactNode;
  footer: ReactNode; children: ReactNode; onSubmit: (e: FormEvent) => void;
}) {
  if (mobile) {
    return (
      <Sheet open={open} onOpenChange={onOpenChange}>
        <SheetContent side="bottom" className="flex max-h-[94dvh] flex-col gap-0 rounded-t-2xl p-0">
          <form onSubmit={onSubmit} className="flex min-h-0 flex-1 flex-col" noValidate>
            <SheetHeader className="shrink-0 border-b p-4">
              <SheetTitle className="pr-8">{title}</SheetTitle>
              <SheetDescription>{description}</SheetDescription>
            </SheetHeader>
            <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">{children}</div>
            <SheetFooter className="sticky bottom-0 shrink-0 flex-row justify-end gap-2 border-t bg-popover p-3 pb-[max(env(safe-area-inset-bottom),0.75rem)]">
              {footer}
            </SheetFooter>
          </form>
        </SheetContent>
      </Sheet>
    );
  }
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent size="3xl">
        <form onSubmit={onSubmit} className="flex min-h-0 flex-1 flex-col" noValidate>
          <DialogHeader>
            <DialogTitle className="pr-8">{title}</DialogTitle>
            <DialogDescription>{description}</DialogDescription>
          </DialogHeader>
          <DialogBody>{children}</DialogBody>
          <DialogFooter>{footer}</DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}

/** MOA start, expiration at state (badge) ng isang department o ng N/A */
function MoaFields({ idPrefix, start, end, errors, startKey, endKey, disabled, warningDays, today, onChange }: {
  idPrefix: string; start: string; end: string; errors: Record<string, string>; startKey: string; endKey: string;
  disabled: boolean; warningDays: number; today?: string; onChange: (start: string, end: string) => void;
}) {
  return (
    <div className="grid gap-3 sm:grid-cols-[1fr_1fr_auto] sm:items-start">
      <Field label="MOA start" htmlFor={`${idPrefix}-moa-start`} error={errors[startKey]}>
        <Input id={`${idPrefix}-moa-start`} type="date" min="2000-01-01" max="2100-12-31" disabled={disabled}
          aria-invalid={Boolean(errors[startKey])} value={start} onChange={(e) => onChange(e.target.value, end)} />
      </Field>
      <Field label="MOA expiration" htmlFor={`${idPrefix}-moa-end`} error={errors[endKey]}>
        <Input id={`${idPrefix}-moa-end`} type="date" min="2000-01-01" max="2100-12-31" disabled={disabled}
          aria-invalid={Boolean(errors[endKey])} value={end} onChange={(e) => onChange(start, e.target.value)} />
      </Field>
      <div className="flex flex-col gap-1.5 sm:pt-0.5">
        <span className="text-sm font-medium">MOA state</span>
        <span className="flex min-h-9 items-center">
          <MoaBadge info={moaInfo(end || null, warningDays, today)} showValid />
        </span>
      </div>
    </div>
  );
}

/**
 * Pagdagdag at pag-edit ng company (host training establishment). Batch 37: lahat ng nae-edit ng company at ng mga
 * department nito: mga detalye, ID, paglalarawan, status, ang immediate supervisor, at bawat department (pangalan, slots,
 * supervisor, approval, status, MOA dates at signed MOA files). Ang company na walang department (N/A) ay may sariling
 * slots, approval at MOA. Ang pag-upload at pagbura ng file ay agad; ang iba ay sa Save.
 */
export function CompanyFormDialog({
  open, onOpenChange, company, natures, semesterId, semesterName, onSaved,
  focusDepartmentId = null, readOnly = false, moaWarningDays = 30, today, onArchiveCompany, onFilesChanged,
}: CompanyFormDialogProps) {
  const mobile = useIsMobile();
  const { online } = useConnection();
  const bodyRef = useRef<HTMLDivElement>(null);

  const [name, setName] = useState(company?.name ?? "");
  const [natureId, setNatureId] = useState(company?.natureId ? String(company.natureId) : "");
  // Batch 29: bahagi-bahaging address; ang lumang tinype ay iniiwan hangga't hindi pinipindot ang "Update address"
  const [address, setAddress] = useState<AddressFormState>(() => initialAddressState(company?.address, company?.addressParts));
  const [location, setLocation] = useState(company?.location ?? "");
  const [contactNumber, setContactNumber] = useState(company?.contactNumber ?? "");
  const [natureOther, setNatureOther] = useState(company?.natureOther ?? "");
  const otherNature = isOtherNature(natures, natureId);
  const [skills, setSkills] = useState<string[]>(company?.skills ?? []);
  // Batch 37: dati ay ibinabalik lang nang hindi nagagalaw; ngayon ay nae-edit
  const [description, setDescription] = useState(company?.description ?? "");
  const [idType, setIdType] = useState(company?.idType ?? "");
  const [idNumber, setIdNumber] = useState(company?.idNumber ?? "");
  const [supervisor, setSupervisor] = useState<SupervisorValue>({
    name: cleanSupervisorText(company?.supervisorName),
    position: cleanSupervisorText(company?.supervisorPosition),
    contact: cleanSupervisorText(company?.supervisorContactNumber),
    email: cleanSupervisorText(company?.supervisorEmail),
  });

  // Departments: "Does this company have departments?"
  const departments = company?.departments ?? [];
  const startedWithDepartments = hasActiveDepartments(departments);
  const [hasDepartments, setHasDepartments] = useState(startedWithDepartments);
  const [rows, setRows] = useState<EditDepartment[]>(() => {
    const list = editableDepartments(departments).map(departmentFrom);
    return list.some((r) => !r.archived) ? list : [...list, blankDepartment()];
  });
  const [na, setNa] = useState<EditNa>(() => naFrom(departments));
  // Q9: No → Yes na may MOA ang N/A: itinatanong (default: ilipat)
  const [moveNaMoa, setMoveNaMoa] = useState(true);
  const askMove = Boolean(company) && !startedWithDepartments && hasDepartments && na.id !== null && naHasMoa(na);

  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState("");
  const [saving, setSaving] = useState(false);
  const archivedCompany = Boolean(company?.archived);
  const locked = readOnly || archivedCompany || !online;

  const clear = (...keys: string[]) =>
    setErrors((prev) => {
      if (!keys.some((k) => k in prev)) return prev;
      const next = { ...prev };
      keys.forEach((k) => delete next[k]);
      return next;
    });

  const setRow = (key: string, change: Partial<EditDepartment>) =>
    setRows((list) => list.map((r) => (r.key === key ? { ...r, ...change } : r)));

  const realWithStudents = rows.filter((r) => r.id !== null && !r.wasArchived && r.filled > 0);
  const placedText = (list: EditDepartment[]) => list.map((d) => `${d.name} (${d.filled})`).join(", ");

  // Q8: bukas sa department na pinili (mula sa "Edit department")
  useEffect(() => {
    if (!focusDepartmentId || !open) return;
    const id = window.setTimeout(() => {
      const el = bodyRef.current?.querySelector<HTMLElement>(`[data-department-id="${focusDepartmentId}"]`);
      if (!el) return;
      el.scrollIntoView({ block: "start", behavior: "smooth" });
      el.querySelector<HTMLElement>("input")?.focus({ preventScroll: true });
    }, 150);
    return () => window.clearTimeout(id);
  }, [focusDepartmentId, open]);

  function validate(): Record<string, string> {
    const e: Record<string, string> = {};
    if (!name.trim()) e.name = "Enter the company name.";
    Object.assign(e, validateAddressState(address));
    const contactProblem = companyContactError(contactNumber);
    if (contactProblem) e.contactNumber = contactProblem;
    const otherProblem = natureOtherError(otherNature, natureOther);
    if (otherProblem) e.natureOther = otherProblem;
    if (idType.trim().length > 255 || idNumber.trim().length > 255) e.idType = "The supervisor ID details are too long.";
    if (description.trim().length > 5000) e.description = "The description is too long (max 5000 characters).";

    const sup = validateSupervisorRequired(supervisor);
    (Object.keys(SUP_FIELDS) as (keyof SupervisorValue)[]).forEach((k) => {
      if (sup[k]) e[`supervisor${SUP_FIELDS[k]}`] = sup[k] as string;
    });

    if (hasDepartments) {
      if (rows.length === 0) e.departments = "Add at least one department, or choose No.";
      else if (rows.every((r) => r.archived)) e.departments = KEEP_ONE_ACTIVE;
      const seen = new Set<string>();
      rows.forEach((r, i) => {
        const at = `departments[${i}].`;
        const n = r.name.trim();
        if (!n) e[`${at}name`] = "Enter the department name.";
        else if (isPlaceholderName(n)) e[`${at}name`] = "Use No when the company has no departments.";
        else if (!r.archived && seen.has(n.toLowerCase())) e[`${at}name`] = "This department is already in the list.";
        else if (!r.archived) seen.add(n.toLowerCase());
        if (!validSlots(r.slots)) e[`${at}slots`] = SLOTS_ERROR;
        else if (Number(r.slots) < r.filled) e[`${at}slots`] = `${r.filled} student(s) are placed here, so slots can't be lower than that.`;
        if (r.archived && !r.wasArchived && r.filled > 0) e[`${at}archived`] = ARCHIVE_DEPARTMENT_BLOCKED(r.filled);
        const ds = validateSupervisor(r.supervisor);
        (Object.keys(SUP_FIELDS) as (keyof SupervisorValue)[]).forEach((k) => {
          if (ds[k]) e[`${at}supervisor${SUP_FIELDS[k]}`] = ds[k] as string;
        });
        const m = moaErrors(r.moaStart, r.moaExpiration);
        if (m.start) e[`${at}moaStart`] = m.start;
        if (m.end) e[`${at}moaExpiration`] = m.end;
      });
    } else {
      if (na.slots.trim() && !validSlots(na.slots)) e.naSlots = NA_SLOTS_ERROR;
      else if (na.filled > 0 && Number(na.slots || 0) < na.filled) e.naSlots = `${na.filled} student(s) are placed in this company, so slots can't be lower than that.`;
      if (realWithStudents.length > 0) e.hasDepartments = `Reassign the students in ${placedText(realWithStudents)} first, then choose No.`;
      const m = moaErrors(na.moaStart, na.moaExpiration);
      if (m.start) e.naMoaStart = m.start;
      if (m.end) e.naMoaExpiration = m.end;
    }
    return e;
  }

  function focusFirstError() {
    window.requestAnimationFrame(() => {
      const el = bodyRef.current?.querySelector<HTMLElement>('[aria-invalid="true"], [data-error]');
      if (!el) return;
      el.scrollIntoView({ block: "center", behavior: "smooth" });
      el.focus({ preventScroll: true });
    });
  }

  function openRowsWithErrors(found: Record<string, string>) {
    setRows((list) => list.map((r, i) => (Object.keys(found).some((k) => k.startsWith(`departments[${i}].supervisor`))
      ? { ...r, supervisorOpen: true } : r)));
  }

  async function handleSubmit(ev: FormEvent) {
    ev.preventDefault();
    if (locked) return;
    setFormError("");
    const found = validate();
    setErrors(found);
    if (Object.keys(found).length > 0) {
      openRowsWithErrors(found);
      focusFirstError();
      return;
    }

    setSaving(true);
    const payload = {
      semesterId,
      name: name.trim(),
      natureId: natureId ? Number(natureId) : null,
      natureOther: otherNature ? natureOther.trim() : null,
      ...addressPayload(address),
      location: address.mode === "parts" ? null : location.trim(),
      contactNumber: contactNumber.trim(),
      supervisorName: supervisor.name.trim(),
      supervisorPosition: supervisor.position.trim(),
      supervisorContactNumber: supervisor.contact.trim(),
      supervisorEmail: supervisor.email.trim(),
      description: description.trim(),
      idType: idType.trim(),
      idNumber: idNumber.trim(),
      skills,
      ...departmentsPayload(hasDepartments, rows, na, askMove && moveNaMoa),
    };

    try {
      const res = company
        ? await api.put<{ id: number; naStudents: number }>(`/coordinator/companies/${company.id}`, payload)
        : await api.post<{ id: number; naStudents: number }>("/coordinator/companies", payload);
      const stay = res.data?.naStudents ?? 0;
      onSaved(`${payload.name} was ${company ? "updated" : "added"}.`
        + (stay > 0 ? ` ${stay} ${stay === 1 ? "student stays" : "students stay"} with no department yet until you assign one.` : ""));
      onOpenChange(false);
    } catch (err) {
      const fields = getFieldErrors(err);
      if (Object.keys(fields).length > 0) {
        setErrors(fields);
        openRowsWithErrors(fields);
        focusFirstError();
      } else {
        setFormError(getErrorMessage(err, "Failed to save the company."));
      }
    } finally {
      setSaving(false);
    }
  }

  const filesChanged = (apply: (files: MoaFileItem[]) => void) => (files: MoaFileItem[]) => {
    apply(files);
    onFilesChanged?.();
  };

  const title = company ? "Edit company" : "Add company";
  const description_ = company
    ? <>Every detail of the company and its departments. Fields marked <span className="text-destructive">*</span> are required.</>
    : <>A new host training establishment for {semesterName}. Fields marked <span className="text-destructive">*</span> are required.</>;

  const footer = (
    <>
      <Button type="button" variant="outline" className="pointer-coarse:h-11" disabled={saving} onClick={() => onOpenChange(false)}>
        {locked ? "Close" : "Cancel"}
      </Button>
      {!locked && (
        <Button type="submit" className="pointer-coarse:h-11" disabled={saving}>
          {saving && <Loader2 className="h-4 w-4 animate-spin" />}
          {saving ? "Saving..." : company ? "Save changes" : "Add company"}
        </Button>
      )}
    </>
  );

  return (
    <Shell mobile={mobile} open={open} onOpenChange={(o) => { if (!saving) onOpenChange(o); }}
      title={title} description={description_} footer={footer} onSubmit={handleSubmit}>
      <div className="flex flex-col gap-8" ref={bodyRef}>
        {readOnly && (
          <Alert><AlertDescription><span className="font-medium">{ARCHIVED_TITLE}</span> {ARCHIVED_COORDINATOR}</AlertDescription></Alert>
        )}
        {!readOnly && !online && (
          <Alert><AlertDescription>You're offline. You can look, but changes need a connection.</AlertDescription></Alert>
        )}
        {!readOnly && archivedCompany && (
          <Alert><AlertDescription>This company is archived. Restore it to make changes.</AlertDescription></Alert>
        )}

        <fieldset disabled={locked} className="flex min-w-0 flex-col gap-8">
          {/* ---- Company details ---- */}
          <section className="flex flex-col gap-4">
            <SectionTitle title="Company details" />
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label="Company name" htmlFor="co-name" required error={errors.name} className="sm:col-span-2">
                <Input id="co-name" maxLength={255} aria-invalid={Boolean(errors.name)} value={name} autoFocus={!focusDepartmentId && !mobile}
                  onChange={(e) => { setName(e.target.value); clear("name"); }} />
              </Field>
              <div className="flex flex-col gap-3">
                <Field label="Nature of business" htmlFor="co-nature" error={errors.natureId}>
                  <NativeSelect id="co-nature" className="w-full" aria-invalid={Boolean(errors.natureId)} value={natureId}
                    onChange={(e) => { setNatureId(e.target.value); clear("natureId", "natureOther"); }}>
                    <NativeSelectOption value="">{NATURE_NOT_SPECIFIED}</NativeSelectOption>
                    {natures.map((n) => <NativeSelectOption key={n.id} value={String(n.id)}>{n.name}</NativeSelectOption>)}
                  </NativeSelect>
                </Field>
                {otherNature && (
                  <Field label={NATURE_OTHER_LABEL} htmlFor="co-nature-other" required error={errors.natureOther}>
                    <Input id="co-nature-other" maxLength={NATURE_OTHER_MAX} aria-invalid={Boolean(errors.natureOther)}
                      value={natureOther} placeholder="e.g. Hospitality"
                      onChange={(e) => { setNatureOther(e.target.value); clear("natureOther"); }} />
                  </Field>
                )}
              </div>
              <Field label="Contact number" htmlFor="co-contact" error={errors.contactNumber} hint={CONTACT_HINT}>
                <Input id="co-contact" maxLength={CONTACT_MAX} aria-invalid={Boolean(errors.contactNumber)} value={contactNumber}
                  onChange={(e) => { setContactNumber(e.target.value); clear("contactNumber"); }} />
              </Field>
              <div className="sm:col-span-2">
                <AddressEditor idPrefix="co-address" label="Company address" state={address} allowText
                  errors={addressErrorsOf(errors)}
                  onChange={(next) => { setAddress(next); clear(...ADDRESS_ERROR_KEYS); }} />
              </div>
              {address.mode !== "parts" && (
                <Field label="Location or landmark" htmlFor="co-location" error={errors.location} className="sm:col-span-2">
                  <Input id="co-location" maxLength={255} value={location} onChange={(e) => setLocation(e.target.value)} />
                </Field>
              )}
              <Field label="Skills needed" htmlFor="co-skills" error={errors.skills} className="sm:col-span-2"
                hint="Used to suggest this company to students. Press Enter or a comma after each skill.">
                <div data-error={errors.skills ? "" : undefined}>
                  <SkillsInput id="co-skills" value={skills} invalid={Boolean(errors.skills)}
                    searchUrl="/coordinator/skills/search" placeholder="e.g. Excel, Customer service"
                    onChange={(next) => { setSkills(next); clear("skills"); }} />
                </div>
              </Field>
              <Field label="Description" htmlFor="co-description" error={errors.description} className="sm:col-span-2"
                hint="What the company does, for your own notes.">
                <Textarea id="co-description" rows={3} maxLength={5000} aria-invalid={Boolean(errors.description)}
                  value={description} onChange={(e) => { setDescription(e.target.value); clear("description"); }} />
              </Field>
              <Field label="ID presented by the supervisor" htmlFor="co-id-type" error={errors.idType} hint="e.g. Company ID">
                <Input id="co-id-type" maxLength={255} aria-invalid={Boolean(errors.idType)} value={idType}
                  onChange={(e) => { setIdType(e.target.value); clear("idType"); }} />
              </Field>
              <Field label="ID number" htmlFor="co-id-number">
                <Input id="co-id-number" maxLength={255} value={idNumber}
                  onChange={(e) => { setIdNumber(e.target.value); clear("idType"); }} />
              </Field>
            </div>
          </section>

          {/* ---- Status at approval ng company ---- */}
          {company && (
            <section className="flex flex-col gap-3 border-t pt-6">
              <SectionTitle title="Status and approval" />
              <div className="grid gap-3 sm:grid-cols-2">
                <div className="flex flex-col gap-1.5">
                  <span className="text-sm font-medium">Company status</span>
                  <div className="flex flex-wrap items-center gap-2">
                    <Badge variant={archivedCompany ? "secondary" : "outline"}>{archivedCompany ? "Archived" : "Active"}</Badge>
                    {onArchiveCompany && !readOnly && online && (
                      <Button type="button" size="sm" variant="outline" className="pointer-coarse:h-11"
                        onClick={() => { onOpenChange(false); onArchiveCompany(company); }}>
                        <Archive className="h-3.5 w-3.5" /> {archivedCompany ? "Restore company" : "Archive company"}
                      </Button>
                    )}
                  </div>
                </div>
                <div className="flex flex-col gap-1.5">
                  <span className="text-sm font-medium">Approval</span>
                  <div><Badge variant="outline">{COMPANY_APPROVED}</Badge></div>
                  <p className="text-xs text-muted-foreground">{COMPANY_APPROVAL_HINT}</p>
                </div>
              </div>
            </section>
          )}

          {/* ---- Immediate supervisor (kailangan ang pangalan) ---- */}
          <section className="flex flex-col gap-4 border-t pt-6">
            <SupervisorFields
              idPrefix="co-sup"
              title="Immediate supervisor"
              description="Used for students whose department has no supervisor."
              value={supervisor}
              errors={supErrorsAt(errors, "supervisor")}
              required
              bare
              onChange={(key, v) => {
                setSupervisor((prev) => ({ ...prev, [key]: v }));
                clear(`supervisor${SUP_FIELDS[key]}`);
              }}
            />
          </section>

          {/* ---- Departments ---- */}
          <section className="flex flex-col gap-4 border-t pt-6">
            <SectionTitle title="Departments" hint={company ? FILES_AT_ONCE : undefined} />
            <div className="flex flex-col gap-2">
              <p id="co-has-dept-label" className="text-sm font-medium">Does this company have departments?</p>
              <div role="radiogroup" aria-labelledby="co-has-dept-label"
                className="inline-flex w-full overflow-hidden rounded-lg border sm:w-auto sm:self-start"
                data-error={errors.hasDepartments ? "" : undefined} tabIndex={errors.hasDepartments ? -1 : undefined}>
                {[{ v: false, label: "No" }, { v: true, label: "Yes" }].map((o) => (
                  <button key={o.label} type="button" role="radio" aria-checked={hasDepartments === o.v}
                    onClick={() => {
                      setHasDepartments(o.v);
                      clear("hasDepartments", "departments", "naSlots");
                      if (o.v && !rows.some((r) => !r.archived)) setRows((list) => [...list, blankDepartment()]);
                    }}
                    className={cn(
                      "min-h-10 flex-1 px-6 text-sm font-medium transition-colors pointer-coarse:min-h-12 sm:flex-none",
                      hasDepartments === o.v ? "bg-primary text-primary-foreground" : "bg-background hover:bg-muted",
                    )}>
                    {o.label}
                  </button>
                ))}
              </div>
              {errors.hasDepartments && <p className="text-sm text-destructive">{errors.hasDepartments}</p>}
            </div>

            {!hasDepartments ? (
              <div className="flex flex-col gap-4 rounded-lg border p-3 sm:p-4" data-department-id={na.id ?? undefined}>
                <p className="inline-flex items-start gap-2 text-sm text-muted-foreground">
                  <Info className="mt-0.5 h-4 w-4 shrink-0" /> Students are placed in the company (no department).
                </p>
                {realWithStudents.length > 0 && !errors.hasDepartments && (
                  <Alert><AlertDescription>Reassign the students in {placedText(realWithStudents)} before choosing No.</AlertDescription></Alert>
                )}
                <div className="grid gap-3 sm:grid-cols-2">
                  <Field label="Slots" htmlFor="co-na-slots" error={errors.naSlots}
                    hint={na.filled > 0 ? `${na.filled} placed in the company` : "1 to 500. Leave it blank if you don't know yet."}>
                    <Input id="co-na-slots" inputMode="numeric" aria-invalid={Boolean(errors.naSlots)} value={na.slots}
                      placeholder="No slots yet"
                      onChange={(e) => { setNa({ ...na, slots: e.target.value.replace(/\D/g, "") }); clear("naSlots"); }} />
                  </Field>
                  <Field label="Approval" htmlFor="co-na-approval" error={errors.naStatus}>
                    <NativeSelect id="co-na-approval" className="w-full" value={na.approved ? "APPROVED" : "PENDING"}
                      onChange={(e) => setNa({ ...na, approved: e.target.value === "APPROVED" })}>
                      <NativeSelectOption value="APPROVED">Approved</NativeSelectOption>
                      <NativeSelectOption value="PENDING">Pending</NativeSelectOption>
                    </NativeSelect>
                  </Field>
                </div>
                <MoaFields idPrefix="co-na" start={na.moaStart} end={na.moaExpiration} errors={errors}
                  startKey="naMoaStart" endKey="naMoaExpiration" disabled={locked} warningDays={moaWarningDays} today={today}
                  onChange={(s, e2) => { setNa({ ...na, moaStart: s, moaExpiration: e2 }); clear("naMoaStart", "naMoaExpiration"); }} />
                {company && (
                  <MoaFilesPanel departmentId={na.id} label={company.name} files={na.files} readOnly={locked}
                    onFilesChange={filesChanged((files) => setNa((prev) => ({ ...prev, files })))} />
                )}
              </div>
            ) : (
              <div className="flex flex-col gap-3">
                {na.filled > 0 && (
                  <Alert>
                    <AlertDescription>
                      {na.filled} {na.filled === 1 ? "student is" : "students are"} placed in the company. They show &quot;No department yet&quot; until you assign one.
                    </AlertDescription>
                  </Alert>
                )}
                {askMove && (
                  <label className="flex items-start gap-3 rounded-lg border border-amber-500/40 bg-amber-500/10 p-3 text-sm">
                    <input type="checkbox" className="mt-0.5 size-4 pointer-coarse:size-5" checked={moveNaMoa}
                      onChange={(e) => setMoveNaMoa(e.target.checked)} />
                    <span>
                      {moveQuestion(na, rows.find((r) => !r.archived)?.name ?? "")}{" "}
                      <span className="text-muted-foreground">Otherwise they stay with the company-only part, which is hidden once it has departments.</span>
                    </span>
                  </label>
                )}
                {rows.map((r, i) => {
                  const at = `departments[${i}].`;
                  const supErr = supErrorsAt(errors, `${at}supervisor`);
                  const supHasError = Object.values(supErr).some(Boolean);
                  return (
                    <fieldset key={r.key} data-department-id={r.id ?? undefined}
                      className={cn("flex min-w-0 flex-col gap-3 rounded-lg border p-3 sm:p-4",
                        r.archived && "bg-muted/40", focusDepartmentId !== null && r.id === focusDepartmentId && "ring-2 ring-primary/40")}>
                      <legend className="px-1 text-xs font-medium text-muted-foreground">
                        Department {i + 1}{r.archived ? " · Archived" : ""}
                      </legend>
                      <div className="grid gap-3 sm:grid-cols-[1fr_8rem_auto] sm:items-start">
                        <Field label="Department name" htmlFor={`dep-${r.key}-name`} required error={errors[`${at}name`]}>
                          <Input id={`dep-${r.key}-name`} maxLength={255} aria-invalid={Boolean(errors[`${at}name`])} value={r.name}
                            placeholder="e.g. MIS Office"
                            onChange={(e) => { setRow(r.key, { name: e.target.value }); clear(`${at}name`); }} />
                        </Field>
                        <Field label="Slots" htmlFor={`dep-${r.key}-slots`} required error={errors[`${at}slots`]}
                          hint={r.filled > 0 ? `${r.filled} placed` : undefined}>
                          <Input id={`dep-${r.key}-slots`} inputMode="numeric" aria-invalid={Boolean(errors[`${at}slots`])} value={r.slots}
                            onChange={(e) => { setRow(r.key, { slots: e.target.value.replace(/\D/g, "") }); clear(`${at}slots`); }} />
                        </Field>
                        {r.id === null && (
                          <Button type="button" variant="ghost" size="icon" className="text-destructive sm:mt-6 pointer-coarse:size-11"
                            aria-label={`Remove department ${i + 1}`} title="Remove this new department"
                            disabled={rows.filter((x) => !x.archived).length === 1 && !r.archived}
                            onClick={() => { setRows((list) => list.filter((x) => x.key !== r.key)); setErrors({}); }}>
                            <Trash2 className="h-4 w-4" />
                          </Button>
                        )}
                      </div>

                      <div className="grid gap-3 sm:grid-cols-2">
                        <Field label="Approval" htmlFor={`dep-${r.key}-approval`} error={errors[`${at}status`]}>
                          <NativeSelect id={`dep-${r.key}-approval`} className="w-full" value={r.approved ? "APPROVED" : "PENDING"}
                            onChange={(e) => setRow(r.key, { approved: e.target.value === "APPROVED" })}>
                            <NativeSelectOption value="APPROVED">Approved</NativeSelectOption>
                            <NativeSelectOption value="PENDING">Pending</NativeSelectOption>
                          </NativeSelect>
                        </Field>
                        <Field label="Status" htmlFor={`dep-${r.key}-status`} error={errors[`${at}archived`]}
                          hint={r.id === null ? "A new department is active." : r.filled > 0 && !r.archived ? `${r.filled} placed: it can't be archived` : undefined}>
                          <NativeSelect id={`dep-${r.key}-status`} className="w-full" value={r.archived ? "archived" : "active"}
                            aria-invalid={Boolean(errors[`${at}archived`])} disabled={r.id === null}
                            onChange={(e) => { setRow(r.key, { archived: e.target.value === "archived" }); clear(`${at}archived`, "departments"); }}>
                            <NativeSelectOption value="active">Active</NativeSelectOption>
                            <NativeSelectOption value="archived">Archived</NativeSelectOption>
                          </NativeSelect>
                        </Field>
                      </div>

                      <button type="button" aria-expanded={r.supervisorOpen}
                        onClick={() => setRow(r.key, { supervisorOpen: !r.supervisorOpen })}
                        className={cn("inline-flex items-center gap-1.5 self-start text-sm text-primary hover:underline pointer-coarse:min-h-11",
                          supHasError && "text-destructive")}>
                        <ChevronDown className={cn("h-4 w-4 transition-transform", r.supervisorOpen && "rotate-180")} />
                        Department supervisor (optional)
                        {r.supervisor.name.trim() && !r.supervisorOpen && <span className="text-muted-foreground">· {r.supervisor.name}</span>}
                      </button>
                      {r.supervisorOpen && (
                        <SupervisorFields idPrefix={`dep-${r.key}-sup`} title="Department supervisor"
                          description="Leave it blank to use the company's immediate supervisor. If you enter a name, also enter the position."
                          value={r.supervisor} errors={supErr} bare
                          onChange={(key, v) => {
                            setRow(r.key, { supervisor: { ...r.supervisor, [key]: v } });
                            clear(`${at}supervisor${SUP_FIELDS[key]}`, ...(key === "name" || key === "position"
                              ? [`${at}supervisorName`, `${at}supervisorPosition`] : []));
                          }} />
                      )}

                      <div className="flex flex-col gap-3 border-t pt-3">
                        <MoaFields idPrefix={`dep-${r.key}`} start={r.moaStart} end={r.moaExpiration} errors={errors}
                          startKey={`${at}moaStart`} endKey={`${at}moaExpiration`} disabled={locked}
                          warningDays={moaWarningDays} today={today}
                          onChange={(s, e2) => { setRow(r.key, { moaStart: s, moaExpiration: e2 }); clear(`${at}moaStart`, `${at}moaExpiration`); }} />
                        {company && (
                          <MoaFilesPanel departmentId={r.id} label={r.name || `Department ${i + 1}`} files={r.files} readOnly={locked}
                            onFilesChange={filesChanged((files) => setRow(r.key, { files }))} />
                        )}
                      </div>
                    </fieldset>
                  );
                })}
                {errors.departments && <p className="text-sm text-destructive" data-error="" tabIndex={-1}>{errors.departments}</p>}
                <Button type="button" variant="outline" className="self-start pointer-coarse:h-11"
                  onClick={() => { setRows((list) => [...list, blankDepartment()]); clear("departments"); }}>
                  <Plus className="h-4 w-4" /> Add department
                </Button>
              </div>
            )}
          </section>
        </fieldset>

        {formError && (
          <Alert variant="destructive"><AlertDescription>{formError}</AlertDescription></Alert>
        )}
      </div>
    </Shell>
  );
}
