import { useState, type FormEvent } from "react";
import { ShieldCheck, UserPlus, X } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage, getFieldErrors } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { requiredHoursError } from "@/lib/requiredHours";
import { EMPTY_FORM, GENDERS, YEARS, courseCodeError, subjectCodeError, validEmail, validateForm } from "@/lib/students";
import { checkContacts } from "@/lib/contactNumbers";
import type { AccountResult, StudentForm, StudentRow } from "@/types/students";
import { ContactNumbersEditor } from "@/components/students/ContactNumbersEditor";
import { CredentialsCard } from "@/components/students/CredentialsCard";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { RequiredMark } from "@/components/ui/label";

interface Props {
  semesterId: number;
  /** Batch 16: code ng program (hal. BSIT), ginagamit kapag walang inilagay sa Course code */
  defaultCourse?: string | null;
  onClose: () => void;
  onCreated: (row: StudentRow) => void;
}

/** Batch 14: dagdag sa form (lahat opsyonal maliban sa account at kumpirmasyon) */
interface AddForm extends StudentForm {
  email: string;
  /** Batch 16: hanggang 5 numero, ang una ang pangunahin */
  contacts: string[];
  requiredHours: string;
  /** record = datos lang (Not registered); login = may default password na (Imported, setup sa unang login) */
  account: "record" | "login";
  attested: boolean;
  /** Batch 16: Subject code ng OJT class (opsyonal dito) */
  ojtSubjectCode: string;
}

const EMPTY: AddForm = { ...EMPTY_FORM, email: "", contacts: [], requiredHours: "", account: "record", attested: false, ojtSubjectCode: "" };

type Errors = Partial<Record<keyof AddForm, string>>;

function Field({ label, required = false, error, hint, children, className }: {
  label: string;
  required?: boolean;
  error?: string;
  hint?: string;
  children: React.ReactNode;
  className?: string;
}) {
  return (
    <label className={`flex flex-col gap-1 text-sm ${className ?? ""}`}>
      <span className="font-medium">
        {label}
        {required && <RequiredMark />}
      </span>
      {children}
      {error ? <span className="text-xs text-destructive">{error}</span>
        : hint ? <span className="text-xs text-muted-foreground">{hint}</span> : null}
    </label>
  );
}

/**
 * Batch 14: "+ Add student" na buong form, inline sa taas ng table. Kaunting datos lang (pangalan, Student ID,
 * Course code, opsyonal na Subject code, email at mga contact number): ang birthday, address at magulang/guardian ay ang student mismo
 * ang maglalagay sa setup ng account. Batch 16: walang sariling pagpaparehistro; Give login kapag kailangan na.
 */
export function AddStudentPanel({ semesterId, defaultCourse, onClose, onCreated }: Props) {
  const [form, setForm] = useState<AddForm>(EMPTY);
  const [errors, setErrors] = useState<Errors>({});
  const [contactErrors, setContactErrors] = useState<Record<number, string>>({});
  const [saving, setSaving] = useState(false);
  const [credentials, setCredentials] = useState<AccountResult | null>(null);

  function set<K extends keyof AddForm>(key: K, value: AddForm[K]) {
    setForm((f) => ({ ...f, [key]: value }));
    setErrors((e) => ({ ...e, [key]: undefined }));
  }

  function validate(f: AddForm): Errors {
    const e: Errors = { ...validateForm({ ...f, course: f.course.trim() || defaultCourse || "" }) };
    if (f.email.trim()) {
      const m = validEmail(f.email);
      if (m) e.email = m;
    }
    const course = courseCodeError(f.course);
    if (course) e.course = course;
    const subject = subjectCodeError(f.ojtSubjectCode);
    if (subject) e.ojtSubjectCode = subject;
    const c = checkContacts(f.contacts);
    if (c.tooMany) e.contacts = c.tooMany;
    else if (Object.keys(c.errors).length > 0) e.contacts = "Check the contact numbers.";
    if (f.requiredHours.trim()) {
      const h = requiredHoursError(f.requiredHours);
      if (h) e.requiredHours = h;
    }
    if (!f.attested) e.attested = "Confirm that the data comes from official school records.";
    return e;
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    const found = validate(form);
    setErrors(found);
    setContactErrors(checkContacts(form.contacts).errors);
    if (Object.keys(found).length > 0) return;

    setSaving(true);
    try {
      const res = await api.post<{ row: StudentRow; credentials: AccountResult | null }>("/coordinator/student-management", {
        semesterId,
        studentNumber: form.studentNumber,
        lastname: form.lastname,
        firstname: form.firstname,
        middleInitial: form.middleInitial,
        gender: form.gender,
        year: form.year,
        course: form.course.trim() || defaultCourse || "",
        ojtSubjectCode: form.ojtSubjectCode.trim() || null,
        email: form.email.trim() || null,
        contacts: checkContacts(form.contacts).values,
        requiredHours: form.requiredHours.trim() ? Number(form.requiredHours) : null,
        account: form.account,
        attested: form.attested,
      });
      const { row, credentials: login } = res.data;
      onCreated(row);
      notify.success(login
        ? `${row.firstname} ${row.lastname} was added and can sign in with the temporary password.`
        : `${row.firstname} ${row.lastname} was added as Not registered. Use Give login when they need to sign in.`);
      setCredentials(login);
      setForm({ ...EMPTY, account: form.account, attested: false });
    } catch (err) {
      const fields = getFieldErrors(err);
      if (Object.keys(fields).length > 0) {
        const { contact, ...rest } = fields as Errors & { contact?: string };
        setErrors({ ...rest, ...(contact ? { contacts: contact } : {}) } as Errors);
      }
      notify.error(getErrorMessage(err, "Couldn't add the student."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <form onSubmit={submit} noValidate className="mb-4 rounded-xl border bg-card p-4" aria-labelledby="add-student-title">
      <div className="mb-3 flex items-center justify-between">
        <h2 id="add-student-title" className="flex items-center gap-2 text-sm font-semibold">
          <UserPlus className="h-4 w-4" /> Add student
        </h2>
        <Button type="button" variant="ghost" size="icon" onClick={onClose} aria-label="Close">
          <X className="h-4 w-4" />
        </Button>
      </div>

      {credentials && (
        <div className="mb-4">
          <CredentialsCard result={credentials} onDone={() => setCredentials(null)} />
        </div>
      )}

      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <Field label="Student ID" required error={errors.studentNumber}>
          <Input value={form.studentNumber} onChange={(e) => set("studentNumber", e.target.value)} autoFocus
            autoComplete="off" aria-invalid={Boolean(errors.studentNumber)} />
        </Field>
        <Field label="Last name" required error={errors.lastname}>
          <Input value={form.lastname} onChange={(e) => set("lastname", e.target.value)} aria-invalid={Boolean(errors.lastname)} />
        </Field>
        <Field label="First name" required error={errors.firstname}>
          <Input value={form.firstname} onChange={(e) => set("firstname", e.target.value)} aria-invalid={Boolean(errors.firstname)} />
        </Field>
        <Field label="Middle initial">
          <Input value={form.middleInitial} maxLength={3} onChange={(e) => set("middleInitial", e.target.value)} />
        </Field>
        <Field label="Sex at birth" required error={errors.gender}>
          <NativeSelect value={form.gender} onChange={(e) => set("gender", e.target.value)} aria-invalid={Boolean(errors.gender)}>
            <NativeSelectOption value="">Select</NativeSelectOption>
            {GENDERS.map((g) => <NativeSelectOption key={g} value={g}>{g}</NativeSelectOption>)}
          </NativeSelect>
        </Field>
        <Field label="Year">
          <NativeSelect value={form.year} onChange={(e) => set("year", e.target.value)}>
            <NativeSelectOption value="">Select</NativeSelectOption>
            {YEARS.map((y) => <NativeSelectOption key={y} value={y}>{y}</NativeSelectOption>)}
          </NativeSelect>
        </Field>
        <Field label="Course" error={errors.course}
          hint={defaultCourse ? `Leave blank to use ${defaultCourse}.` : "e.g. BSIT"}>
          <Input value={form.course} placeholder={defaultCourse ?? ""} maxLength={50} autoCapitalize="characters"
            onChange={(e) => set("course", e.target.value)} aria-invalid={Boolean(errors.course)} />
        </Field>
        <Field label="Subject code" error={errors.ojtSubjectCode} hint="Optional. e.g. C223-C224">
          <Input value={form.ojtSubjectCode} maxLength={50} autoCapitalize="characters"
            onChange={(e) => set("ojtSubjectCode", e.target.value)} aria-invalid={Boolean(errors.ojtSubjectCode)} />
        </Field>
        <Field label="Required hours" error={errors.requiredHours} hint="Leave blank to use the program's hours.">
          <Input value={form.requiredHours} inputMode="decimal" onChange={(e) => set("requiredHours", e.target.value)}
            aria-invalid={Boolean(errors.requiredHours)} />
        </Field>
        <Field label="Email" error={errors.email} className="sm:col-span-2"
          hint="Optional. They can add or change it when they set up their account.">
          <Input type="email" value={form.email} autoComplete="off" onChange={(e) => set("email", e.target.value)}
            aria-invalid={Boolean(errors.email)} />
        </Field>
        <div className="flex flex-col gap-1 text-sm sm:col-span-2">
          <span className="font-medium">Contact numbers</span>
          <ContactNumbersEditor value={form.contacts} errors={contactErrors} error={errors.contacts}
            onChange={(v) => { set("contacts", v); setContactErrors({}); }} />
          {!errors.contacts && <span className="text-xs text-muted-foreground">Optional. Up to 5 numbers.</span>}
        </div>
      </div>

      <fieldset className="mt-4 flex flex-col gap-2">
        <legend className="mb-1 text-sm font-medium">Account</legend>
        <label className="flex items-start gap-2 text-sm">
          <input type="radio" name="add-account" className="mt-1 size-4 accent-primary" checked={form.account === "record"}
            onChange={() => set("account", "record")} />
          <span>
            <span className="font-medium">Record only (Not registered)</span>
            <span className="block text-xs text-muted-foreground">
              You can track and place them now. They can't sign in until you use Give login.
            </span>
          </span>
        </label>
        <label className="flex items-start gap-2 text-sm">
          <input type="radio" name="add-account" className="mt-1 size-4 accent-primary" checked={form.account === "login"}
            onChange={() => set("account", "login")} />
          <span>
            <span className="font-medium">Create a login now</span>
            <span className="block text-xs text-muted-foreground">
              Temporary password: Student ID + first letter of the first name + first letter of the last name, in capital
              letters, for 30 days. They choose their own password and accept the privacy notice on first sign-in.
            </span>
          </span>
        </label>
      </fieldset>

      <div className="mt-4 flex flex-col gap-2 rounded-lg border bg-muted/30 p-3">
        <label className="flex items-start gap-2 text-sm">
          <input type="checkbox" className="mt-1 size-4 accent-primary" checked={form.attested}
            onChange={(e) => set("attested", e.target.checked)} aria-invalid={Boolean(errors.attested)}
            aria-describedby="add-student-privacy" />
          <span>I confirm this comes from official school records (class list or registrar).<RequiredMark /></span>
        </label>
        {errors.attested && <span className="text-xs text-destructive">{errors.attested}</span>}
        <p id="add-student-privacy" className="flex items-start gap-2 text-xs text-muted-foreground">
          <ShieldCheck className="mt-0.5 h-3.5 w-3.5 shrink-0" aria-hidden />
          Only what's needed for the practicum is collected here. Birthday, address and parent or guardian are added by the
          student when they set up their account and accept the privacy notice. Your name and the date are saved with this record.
        </p>
      </div>

      <div className="mt-4 flex flex-wrap items-center justify-end gap-2">
        <Button type="button" variant="outline" onClick={onClose}>Done</Button>
        <Button type="submit" disabled={saving}>{saving ? "Adding..." : "Add student"}</Button>
      </div>
    </form>
  );
}
