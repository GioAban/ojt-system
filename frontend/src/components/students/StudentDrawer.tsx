import { AddressCell } from "@/components/address/AddressCell";
import type { AddressInput } from "@/lib/address";
import { useEffect, useState } from "react";
import { CompanyHistory } from "@/components/students/CompanyHistory";
import { InfoItem, InfoSection, PlacementSections } from "@/components/students/StudentInfoSections";
import { StudentCompliance } from "@/components/students/StudentCompliance";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { GENDERS, YEARS, courseCodeError, fullName, required, subjectCodeError, validNumber } from "@/lib/students";
import { contactsOf } from "@/lib/contactNumbers";
import { ContactNumbersCell } from "@/components/students/ContactNumbersCell";
import { courseLine } from "@/lib/courseLine";
import { cn } from "@/lib/utils";
import { EditableCell } from "@/components/tracking/EditableCell";
import { SelectCell } from "@/components/students/SelectCell";
import type { StudentDetail, StudentRow } from "@/types/students";
import { RecordSource } from "@/components/students/RecordSource";
import { AccountPanel } from "@/components/students/AccountPanel";
import { RemoveStudentPhoto, StudentPhotoAvatar } from "@/components/students/StudentPhoto";
import { ConfirmDialog } from "@/components/ConfirmDialog";
import { ConfirmedEmailCell } from "./ConfirmedEmailCell";
import { StudentSkillsEditor } from "@/components/skills/StudentSkillsEditor";
import { Input } from "@/components/ui/input";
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
  gender: "Sex at birth",
  year: "Year",
  course: "Course",
  ojtSubjectCode: "Subject code",
  contact: "Contact",
  contacts: "Contact numbers",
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

  useEffect(() => {
    if (studentId === null) return;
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

  async function saveAddress(payload: { address: string | null; addressParts: AddressInput | null; previous: string }) {
    if (studentId === null) return;
    const res = await api.patch<StudentRow>(`/coordinator/student-management/${studentId}/address`, payload);
    setDetail((cur) => (cur ? { ...cur, student: res.data } : cur));
    onRowChange?.(res.data);
    notify.success("Address updated.");
  }

  async function resetAccount() {
    if (studentId === null) return;
    setSaving(true);
    try {
      const res = await api.post<StudentRow>(`/coordinator/student-management/${studentId}/reset-account`);
      setDetail((cur) => (cur ? { ...cur, student: res.data } : cur));
      onRowChange?.(res.data);
      setConfirmReset(false);
      notify.success("Account reset. The student is Not registered now. Use Give login when they need to sign in.");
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
          {/* Batch 38: ang photo ng student (initials kapag wala) */}
          <div className="flex items-center gap-3 pr-8">
            {d && <StudentPhotoAvatar studentId={d.student.id} firstname={d.student.firstname} lastname={d.student.lastname}
              name={fullName(d.student)} photoVersion={d.photoVersion} />}
            <div className="flex min-w-0 flex-col gap-1">
              <SheetTitle>{d ? fullName(d.student) : "Student"}</SheetTitle>
              <SheetDescription>
                {d ? [d.student.studentNumber, courseLine(d.student)].filter(Boolean).join(" · ") : "Student profile"}
              </SheetDescription>
              {d?.photoVersion && (
                <RemoveStudentPhoto studentId={d.student.id}
                  onRemoved={() => setDetail((cur) => (cur ? { ...cur, photoVersion: null } : cur))} />
              )}
            </div>
          </div>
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
                  <EditableCell value={d.student.subjectCode} label="Course" maxLength={50} validate={(v) => required("Course")(v) ?? courseCodeError(v)} onSave={(v) => saveField("course", v)} />
                </EditItem>
                <EditItem label="Subject code">
                  <EditableCell value={d.student.ojtSubjectCode ?? null} label="Subject code" maxLength={50} placeholder="e.g. C223-C224"
                    validate={subjectCodeError} onSave={(v) => saveField("ojtSubjectCode", v)} />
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
                <EditItem label="Sex at birth">
                  <SelectCell value={d.student.gender} label="Sex at birth" options={GENDERS} onSave={(v) => saveField("gender", v)} />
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
                <EditItem label="Contact numbers" wide>
                  <ContactNumbersCell value={contactsOf(d.student)} onSave={(v) => saveField("contacts", v)} />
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
                      {/* Batch 29: address form sa dialog; ang buong tinype ay puwede sa coordinator (Q5) */}
                      <AddressCell address={d.student.address} parts={d.student.addressParts} required={false}
                        dialogTitle={`Address of ${fullName(d.student)}`} onSave={saveAddress} />
                    </EditItem>
                  </>
                ) : (
                  // Batch 14: sensitibong datos: ang student ang maglalagay pagkatapos mag-register (at pumayag sa privacy notice)
                  <EditItem label="Birthday, address, parent and guardian" wide>
                    <span className="block px-2 py-1 text-xs text-muted-foreground">
                      Added by the student when they set up their account and accept the privacy notice.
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

              {d.record && <RecordSource record={d.record} />}
              <AccountPanel
                student={d.student}
                onRowChange={(row: StudentRow) => {
                  setDetail((cur) => (cur && cur.student.id === row.id ? { ...cur, student: row } : cur));
                  onRowChange?.(row);
                }}
              />
              <details className="rounded-lg border p-3 text-sm">
                <summary className="cursor-pointer font-medium">More account options</summary>
                <div className="mt-3 flex flex-col gap-3">
                  {d.student.accountState !== "NOT_REGISTERED" && (
                    <>
                      <p className="text-xs text-muted-foreground">
                        Type a password for them instead of the temporary one. They still choose their own when they sign in.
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
                      <Button type="button" size="sm" className="w-fit" disabled={saving || !password} onClick={() => void savePassword()}>
                        {saving ? "Saving..." : "Set password"}
                      </Button>
                    </>
                  )}
                  <p className="text-xs text-muted-foreground">
                    Reset account removes the email, password and Google sign-in. The student becomes Not registered; their data stays.
                  </p>
                  <Button type="button" variant="outline" size="sm" className="w-fit" disabled={saving} onClick={() => setConfirmReset(true)}>
                    Reset account
                  </Button>
                </div>
              </details>
            </>
          )}
        </div>
      </SheetContent>

      <ConfirmDialog
        open={confirmReset}
        title="Reset this account?"
        description="The email, password and Google sign-in are removed and the student becomes Not registered. Their data and work stay."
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
