import { useEffect, useState } from "react";
import { CompanyHistory } from "@/components/students/CompanyHistory";
import { InfoItem, InfoSection, PlacementSections } from "@/components/students/StudentInfoSections";
import { StudentCompliance } from "@/components/students/StudentCompliance";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { GENDERS, YEARS, defaultPassword, fullName, required, validNumber, validOptionalPhone } from "@/lib/students";
import { cn } from "@/lib/utils";
import { EditableCell } from "@/components/tracking/EditableCell";
import { SelectCell } from "@/components/students/SelectCell";
import type { ApprovalResult, StudentDetail, StudentRow } from "@/types/students";
import { AccountStateBadge } from "@/components/students/AccountStateBadge";
import { accountStateOf } from "@/lib/accountState";
import { RecordSource } from "@/components/students/RecordSource";
import { CredentialsCard } from "@/components/students/CredentialsCard";
import { ConfirmDialog } from "@/components/ConfirmDialog";
import { ConfirmedEmailCell } from "./ConfirmedEmailCell";
import { StudentSkillsEditor } from "@/components/skills/StudentSkillsEditor";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetHeader,
  SheetTitle,
} from "@/components/ui/sheet";
import { useOnRefresh } from "@/lib/refresh";
import { DeployDialog } from "@/components/tracking/DeployDialog";

interface Props {
  studentId: number | null;
  onClose: () => void;
  onRowChange?: (row: StudentRow) => void;
}

const LABELS: Record<string, string> = {
  studentNumber: "Student ID",
  lastname: "Last name",
  firstname: "First name",
  middleInitial: "Middle initial",
  gender: "Gender",
  year: "Year",
  course: "Course",
  contact: "Contact",
  email: "Email",
  birthday: "Birthday",
  parent: "Parent",
  guardian: "Guardian",
  address: "Address",
};

function EditItem({ label, wide, children }: { label: string; wide?: boolean; children: React.ReactNode }) {
  return (
    <div className={cn("flex min-w-0 flex-col gap-0.5", wide && "col-span-2")}>
      <dt className="text-xs text-muted-foreground">{label}</dt>
      <dd className="-mx-2 text-sm">{children}</dd>
    </div>
  );
}

export function StudentDrawer({ studentId, onClose, onRowChange }: Props) {
  const [detail, setDetail] = useState<StudentDetail | null>(null);
  const [error, setError] = useState("");
  const [loadedId, setLoadedId] = useState<number | null>(null);
  const [password, setPassword] = useState("");
  const [editDeploy, setEditDeploy] = useState(false);
  const [passwordError, setPasswordError] = useState("");
  const [saving, setSaving] = useState(false);
  const [confirmReset, setConfirmReset] = useState(false);
  const [createEmail, setCreateEmail] = useState("");
  const [createError, setCreateError] = useState("");
  const [credentials, setCredentials] = useState<ApprovalResult | null>(null);

  useEffect(() => {
    if (studentId === null) return;
    setCredentials(null);
    setCreateEmail("");
    setCreateError("");
    setPassword("");
    let cancelled = false;
    api
      .get<StudentDetail>(`/coordinator/student-management/${studentId}`)
      .then((res) => {
        if (cancelled) return;
        setDetail(res.data);
        setError("");
        setLoadedId(studentId);
      })
      .catch((err) => {
        if (cancelled) return;
        setError(getErrorMessage(err, "Couldn't load the student."));
        setLoadedId(studentId);
      });
    return () => {
      cancelled = true;
    };
  }, [studentId]);

  // Refresh sa top nav: datos lang ang kinukuha ulit; hindi binubura ang tinatype (email, password)
  useOnRefresh(() => {
    if (studentId === null) return;
    const id = studentId;
    api
      .get<StudentDetail>(`/coordinator/student-management/${id}`)
      .then((res) => {
        if (res.data.student.id === id) setDetail(res.data);
      })
      .catch(() => {
        // mananatili ang nakikitang datos
      });
  });

  const loading = studentId !== null && loadedId !== studentId;
  const d = !loading && detail?.student.id === studentId ? detail : null;

  async function savePassword() {
    if (studentId === null) return;
    if (password.length < 8) {
      setPasswordError("Use at least 8 characters.");
      return;
    }
    setSaving(true);
    setPasswordError("");
    try {
      await api.post(`/coordinator/student-management/${studentId}/password`, { password });
      setPassword("");
      notify.success(`Password changed for ${d ? d.student.firstname + " " + d.student.lastname : "the student"}.`);
    } catch (err) {
      setPasswordError(getErrorMessage(err, "Couldn't change the password."));
    } finally {
      setSaving(false);
    }
  }

  /** Nagse-save ng isang field ng student; may toast sa bawat update */
  async function saveField(field: string, value: string) {
    if (studentId === null) return;
    const res = await api.patch<StudentRow>(`/coordinator/student-management/${studentId}`, { field, value });
    const clean = value.trim() || null;
    setDetail((cur) =>
      cur
        ? {
            ...cur,
            student: res.data,
            parent: field === "parent" ? clean : cur.parent,
            guardian: field === "guardian" ? clean : cur.guardian,
          }
        : cur,
    );
    onRowChange?.(res.data);
    notify.success(`${LABELS[field] ?? "Field"} updated.`);
  }

  function applyRowChange(email: string) {
    if (!detail) return;
    const row: StudentRow = { ...detail.student, email, registered: true, accountState: "REGISTERED" };
    setDetail({ ...detail, student: row });
    onRowChange?.(row);
  }

  async function createAccount() {
    if (studentId === null) return;
    setSaving(true);
    setCreateError("");
    try {
      const res = await api.post<ApprovalResult>(`/coordinator/student-management/${studentId}/create-account`, {
        email: createEmail.trim() || detail?.student.email || "",
      });
      setCredentials(res.data);
      setCreateEmail("");
      applyRowChange(res.data.email);
      notify.success("Account created.");
    } catch (err) {
      setCreateError(getErrorMessage(err, "Couldn't create the account."));
    } finally {
      setSaving(false);
    }
  }

  async function resetPassword() {
    if (studentId === null) return;
    setSaving(true);
    try {
      const res = await api.post<ApprovalResult>(`/coordinator/student-management/${studentId}/reset-password`);
      setCredentials(res.data);
      notify.success("Password reset to the default.");
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't reset the password."));
    } finally {
      setSaving(false);
    }
  }

  async function resetAccount() {
    if (studentId === null) return;
    setSaving(true);
    try {
      const res = await api.post<StudentRow>(`/coordinator/student-management/${studentId}/reset-account`);
      setDetail((cur) => (cur ? { ...cur, student: res.data } : cur));
      onRowChange?.(res.data);
      setConfirmReset(false);
      setCredentials(null);
      notify.success("Account reset. The student can request an account again with the enrollment link.");
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't reset the account."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Sheet open={studentId !== null} onOpenChange={(o) => !o && onClose()}>
      <SheetContent className="w-full overflow-y-auto sm:max-w-md">
        <SheetHeader>
          <SheetTitle>{d ? fullName(d.student) : "Student"}</SheetTitle>
          <SheetDescription>
            {d ? `${d.student.studentNumber} · ${d.student.subjectCode}` : "Student profile"}
          </SheetDescription>
        </SheetHeader>

        <div className="flex flex-col gap-4 px-4 pb-6">
          {loading && (
            <div className="flex flex-col gap-3">
              <Skeleton className="h-5 w-1/2" />
              <Skeleton className="h-24 w-full" />
              <Skeleton className="h-24 w-full" />
            </div>
          )}

          {!loading && error && <p className="text-sm text-destructive">{error}</p>}

          {d && (
            <>
              <PlacementSections
                d={d}
                deployedExtra={
                  // Deployed o Completed lang ang may petsa ng pag-deploy na puwedeng baguhin
                  ["deployed", "completed"].includes(d.student.status.trim().toLowerCase()) && (
                    <button
                      type="button"
                      onClick={() => setEditDeploy(true)}
                      className="text-xs font-medium text-primary hover:underline pointer-coarse:py-2"
                    >
                      Edit
                    </button>
                  )
                }
              />

              <section className="border-t pt-4">
                <h3 className="mb-3 text-sm font-semibold">Progress</h3>
                <StudentCompliance key={`compliance-${d.student.id}`} studentId={d.student.id} />
              </section>

              <InfoSection title="Student info">
                <EditItem label="Student ID">
                  <EditableCell value={d.student.studentNumber} label="Student ID" maxLength={50} validate={(v) => validNumber(v)} onSave={(v) => saveField("studentNumber", v)} />
                </EditItem>
                <EditItem label="Course">
                  <EditableCell value={d.student.subjectCode} label="Course" maxLength={50} validate={required("Course")} onSave={(v) => saveField("course", v)} />
                </EditItem>
                <EditItem label="Last name">
                  <EditableCell value={d.student.lastname} label="Last name" maxLength={100} validate={required("Last name")} onSave={(v) => saveField("lastname", v)} />
                </EditItem>
                <EditItem label="First name">
                  <EditableCell value={d.student.firstname} label="First name" maxLength={100} validate={required("First name")} onSave={(v) => saveField("firstname", v)} />
                </EditItem>
                <EditItem label="Middle initial">
                  <EditableCell value={d.student.middleInitial} label="Middle initial" maxLength={3} onSave={(v) => saveField("middleInitial", v)} />
                </EditItem>
                <EditItem label="Gender">
                  <SelectCell value={d.student.gender} label="Gender" options={GENDERS} onSave={(v) => saveField("gender", v)} />
                </EditItem>
                <EditItem label="Year">
                  <SelectCell value={d.student.year} label="Year" options={YEARS} onSave={(v) => saveField("year", v)} />
                </EditItem>
              </InfoSection>

              <InfoSection title="Contact and personal">
                <EditItem label="Email">
                  {d.student.registered ? (
                    <ConfirmedEmailCell value={d.student.email} name={`${d.student.firstname} ${d.student.lastname}`} onSave={(v) => saveField("email", v)} />
                  ) : (
                    // Batch 14: ang email ng record ay opsyonal; kapag ito rin ang ginamit sa pag-register, kusang naiuugnay
                    <EditableCell value={d.student.email} label="Email" kind="email" maxLength={255} placeholder="Optional"
                      validate={(v) => (!v.trim() || /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(v.trim()) ? null : "Enter a valid email.")}
                      onSave={(v) => saveField("email", v)} />
                  )}
                </EditItem>
                <EditItem label="Contact">
                  <EditableCell value={d.student.contact} label="Contact" placeholder="One or more numbers" maxLength={255} validate={validOptionalPhone} onSave={(v) => saveField("contact", v)} />
                </EditItem>
                {d.student.registered ? (
                  <>
                    <EditItem label="Birthday (YYYY-MM-DD)">
                      <EditableCell value={d.student.birthday ? d.student.birthday.slice(0, 10) : ""} label="Birthday" maxLength={10} onSave={(v) => saveField("birthday", v)} />
                    </EditItem>
                    <EditItem label="Parent">
                      <EditableCell value={d.parent} label="Parent" maxLength={255} onSave={(v) => saveField("parent", v)} />
                    </EditItem>
                    <EditItem label="Guardian">
                      <EditableCell value={d.guardian} label="Guardian" maxLength={255} onSave={(v) => saveField("guardian", v)} />
                    </EditItem>
                    <EditItem label="Address" wide>
                      <EditableCell value={d.student.address} label="Address" maxLength={255} onSave={(v) => saveField("address", v)} />
                    </EditItem>
                  </>
                ) : (
                  // Batch 14: sensitibong datos: ang student ang maglalagay pagkatapos mag-register (at pumayag sa privacy notice)
                  <EditItem label="Birthday, address, parent and guardian" wide>
                    <span className="block px-2 py-1 text-xs text-muted-foreground">
                      Added by the student after they register and accept the privacy notice.
                    </span>
                  </EditItem>
                )}
              </InfoSection>

              <CompanyHistory key={`history-${d.student.id}`} studentId={d.student.id} />

              <section className="border-t pt-4">
                <StudentSkillsEditor
                  key={d.student.id}
                  variant="plain"
                  endpoint={`/coordinator/skills/students/${d.student.id}`}
                  searchUrl="/coordinator/skills/search"
                  description="Used to suggest companies to this student. Press Enter or a comma after each one."
                />
              </section>

              {Object.keys(d.requirements).length > 0 && (
                <InfoSection title="Requirements">
                  {Object.entries(d.requirements).map(([k, v]) => (
                    <InfoItem key={k} label={k} value={String(v)} />
                  ))}
                </InfoSection>
              )}

              <section className="border-t pt-4">
                <h3 className="mb-2 flex flex-wrap items-center gap-2 text-sm font-semibold">
                  Account
                  <AccountStateBadge state={d.record?.accountState ?? accountStateOf(d.student)} showRegistered />
                </h3>
                {d.record && <RecordSource record={d.record} />}
                {credentials && (
                  <div className="mb-3">
                    <CredentialsCard result={credentials} onDone={() => setCredentials(null)} />
                  </div>
                )}
                {d.student.registered ? (
                  <div className="flex flex-col gap-3">
                    <p className="text-xs text-muted-foreground">
                      Registered with {d.student.email}. Reset the password to the default
                      ({defaultPassword(d.student.studentNumber, d.student.lastname, d.student.firstname)}), or type one yourself.
                      The student must change it after logging in.
                    </p>
                    <div className="flex flex-col gap-1">
                      <Input
                        type="password"
                        autoComplete="new-password"
                        placeholder="New password (min. 8 characters)"
                        value={password}
                        maxLength={72}
                        aria-label="New password"
                        aria-invalid={Boolean(passwordError)}
                        onChange={(e) => {
                          setPassword(e.target.value);
                          setPasswordError("");
                        }}
                      />
                      {passwordError && <p className="text-xs text-destructive">{passwordError}</p>}
                    </div>
                    <div className="flex flex-wrap gap-2">
                      <Button type="button" size="sm" disabled={saving || !password} onClick={() => void savePassword()}>
                        {saving ? "Saving..." : "Set password"}
                      </Button>
                      <Button type="button" variant="outline" size="sm" disabled={saving} onClick={() => void resetPassword()}>
                        Reset to default password
                      </Button>
                      <Button type="button" variant="outline" size="sm" disabled={saving} onClick={() => setConfirmReset(true)}>
                        Reset account
                      </Button>
                    </div>
                  </div>
                ) : (
                  <div className="flex flex-col gap-3">
                    {d.record?.accountState === "PENDING" ? (
                      <p className="rounded-lg border border-[var(--chart-3)]/60 bg-[var(--chart-3)]/10 p-2 text-xs">
                        Someone registered with this Student ID. Open Students → Registrations and use Compare and link to
                        confirm it's this student.
                      </p>
                    ) : (
                      <p className="text-xs text-muted-foreground">
                        Not registered: they can't sign in yet. Best: ask them to register with your enrollment link
                        (Students → Registrations shows the link and QR) using Student ID {d.student.studentNumber}; their
                        account links to this record{d.student.email ? `, automatically when they use ${d.student.email}` : " once you confirm it"}.
                      </p>
                    )}
                    <p className="text-xs text-muted-foreground">
                      Or create a login here (the password will be{" "}
                      {defaultPassword(d.student.studentNumber, d.student.lastname, d.student.firstname)}).
                    </p>
                    <div className="flex flex-col gap-1">
                      <Label htmlFor="drawer-create-email" required={!d.student.email}>Student email</Label>
                      <Input
                        id="drawer-create-email"
                        type="email"
                        autoComplete="off"
                        placeholder={d.student.email ?? "Student email"}
                        value={createEmail}
                        aria-invalid={Boolean(createError)}
                        onChange={(e) => {
                          setCreateEmail(e.target.value);
                          setCreateError("");
                        }}
                      />
                      {createError && <p className="text-xs text-destructive">{createError}</p>}
                    </div>
                    <div>
                      <Button type="button" size="sm" disabled={saving || (!createEmail.trim() && !d.student.email) || d.record?.accountState === "PENDING"} onClick={() => void createAccount()}>
                        {saving ? "Creating..." : "Create account"}
                      </Button>
                    </div>
                  </div>
                )}
              </section>
            </>
          )}
        </div>
      </SheetContent>

      <ConfirmDialog
        open={confirmReset}
        title="Reset this account?"
        description="The email, password and Google sign-in are removed and the student becomes Not registered. Their data and work stay. They can register again with your link."
        confirmLabel="Reset account"
        loading={saving}
        onConfirm={() => void resetAccount()}
        onCancel={() => setConfirmReset(false)}
      />

      <DeployDialog
        open={editDeploy && d !== null}
        onOpenChange={setEditDeploy}
        mode="edit"
        who={d ? `${d.student.firstname} ${d.student.lastname}`.trim() : "the student"}
        initial={d?.deployedAt ?? d?.deployedDate ?? null}
        onConfirm={async (deployedAt) => {
          if (!d) return;
          try {
            const res = await api.patch<{ deployedAt: string }>(
              `/coordinator/students/${d.student.id}/deployment`,
              { deployedAt },
            );
            setDetail((cur) => (cur && cur.student.id === d.student.id ? { ...cur, deployedAt: res.data.deployedAt } : cur));
          } catch (err) {
            throw new Error(getErrorMessage(err, "Couldn't save the deploy date."), { cause: err });
          }
        }}
      />
    </Sheet>
  );
}
