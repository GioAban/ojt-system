import { useEffect, useState, type FormEvent } from "react";
import api from "@/lib/api";
import { nowLocalInput } from "@/lib/dates";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import type { CompanySlots, DeployableStudent, DeploymentDepartment } from "@/types/company";
import { CHOOSE_DEPARTMENT, deployFields, SLOTS_DEFAULT, slotsValue } from "@/lib/companyDepartments";
import { PlacementProblem } from "@/components/companies/PlacementProblem";
import { Button } from "@/components/ui/button";
import { SearchableSelect } from "@/components/ui/combobox";
import {
  Dialog,
  DialogBody,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label, RequiredMark } from "@/components/ui/label";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";

interface CompanyOption {
  id: number;
  name: string;
}

interface Props {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Naka-pili na ang company (Deployed students); wala = pipili (Company information) */
  company?: CompanyOption | null;
  /** Mga company na pagpipilian kapag walang company */
  companies?: CompanyOption[];
  /** Naka-pili na ang student (Change company) */
  student?: { id: number; name: string } | null;
  onDone: () => void;
}

/**
 * Pag-deploy (o paglipat) ng student sa isang company at department. Ang server ang nagsusulat ng kasaysayan
 * (iisang service), sumusuri ng slots, at kinakansela ang ibang naghihintay na application ng student.
 */
export function DeployStudentDialog({ open, onOpenChange, company, companies = [], student, onDone }: Props) {
  const [companyId, setCompanyId] = useState<number | null>(company?.id ?? null);
  const [transfer, setTransfer] = useState(Boolean(student));
  const [options, setOptions] = useState<DeployableStudent[] | null>(null);
  const [studentId, setStudentId] = useState<string | null>(student ? String(student.id) : null);
  const [departments, setDepartments] = useState<DeploymentDepartment[] | null>(null);
  const [departmentId, setDepartmentId] = useState("");
  // Batch 17: company na walang department → walang Department; slots kapag wala pa
  const [hasDepartments, setHasDepartments] = useState<boolean | undefined>(undefined);
  const [companySlots, setCompanySlots] = useState<CompanySlots | null>(null);
  const [slots, setSlots] = useState(String(SLOTS_DEFAULT));
  const [deployedAt, setDeployedAt] = useState(nowLocalInput());
  const [startDate, setStartDate] = useState("");
  const [reason, setReason] = useState("");
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);

  // Mga student na puwedeng i-deploy at mga department ng napiling company
  useEffect(() => {
    if (!open || companyId === null) return;
    let cancelled = false;
    Promise.all([
      api.get<DeployableStudent[]>(`/coordinator/companies/${companyId}/deployable`, { params: { transfer } }),
      api.get<{ departments: DeploymentDepartment[]; hasDepartments?: boolean; companySlots?: CompanySlots | null }>(
        `/coordinator/companies/${companyId}/deployments`),
    ])
      .then(([s, d]) => {
        if (cancelled) return;
        setOptions(s.data);
        setDepartments(d.data.departments);
        setHasDepartments(d.data.hasDepartments ?? true);
        setCompanySlots(d.data.companySlots ?? null);
        const free = d.data.departments.filter((x) => x.filled < x.slots);
        setDepartmentId((cur) => cur || (free.length === 1 ? String(free[0].id) : ""));
      })
      .catch((err) => {
        if (!cancelled) setError(getErrorMessage(err, "Couldn't load the students and departments."));
      });
    return () => {
      cancelled = true;
    };
  }, [open, companyId, transfer]);

  const fields = deployFields(departments === null ? undefined : hasDepartments, companySlots);

  const chosen = options?.find((o) => String(o.studentId) === studentId) ?? null;
  const isTransfer = Boolean(chosen?.currentCompany) || Boolean(student);
  const studentOptions = (options ?? []).map((o) => ({
    value: String(o.studentId),
    label: `${o.name} · ${o.studentNumber}`,
    hint: o.currentCompany ? `Now at ${o.currentCompany}` : (o.section ?? undefined),
  }));
  if (student && !studentOptions.some((o) => o.value === String(student.id))) {
    studentOptions.unshift({ value: String(student.id), label: student.name, hint: "This student" });
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    setError("");
    if (companyId === null) return setError("Choose a company.");
    if (!studentId) return setError("Choose a student.");
    if (fields.showDepartment && !departmentId) return setError(CHOOSE_DEPARTMENT);
    const slotCount = fields.askSlots ? slotsValue(slots) : null;
    if (fields.askSlots && slotCount === null) return setError("Slots must be a number from 1 to 500.");
    setSaving(true);
    try {
      await api.post(`/coordinator/companies/${companyId}/deployments`, {
        studentId: Number(studentId),
        departmentId: fields.showDepartment ? Number(departmentId) : null,
        slots: slotCount,
        deployedAt: deployedAt || null,
        startDate: startDate || null,
        reason: reason.trim() || null,
      });
      const who = chosen?.name ?? student?.name ?? "The student";
      notify.success(`${who} is now deployed.`);
      onOpenChange(false);
      onDone();
    } catch (err) {
      setError(getErrorMessage(err, "Couldn't deploy the student."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onOpenChange={(o) => { if (!saving) onOpenChange(o); }}>
      <DialogContent size="lg">
        <form noValidate onSubmit={submit} className="flex min-h-0 flex-1 flex-col">
          <DialogHeader>
            <DialogTitle>{student && company ? `Assign a department: ${student.name}` : student ? `Change company: ${student.name}` : company ? `Deploy a student to ${company.name}` : "Deploy a student"}</DialogTitle>
            <DialogDescription>
              The student is marked Deployed. Their company history keeps every earlier placement, and their other
              pending applications are cancelled.
            </DialogDescription>
          </DialogHeader>
          <DialogBody className="flex flex-col gap-4">
            {!company && (
              <div className="flex flex-col gap-2">
                <Label htmlFor="deploy-company">Company<RequiredMark /></Label>
                <NativeSelect id="deploy-company" value={companyId === null ? "" : String(companyId)}
                  onChange={(e) => {
                    setCompanyId(e.target.value ? Number(e.target.value) : null);
                    setDepartmentId("");
                    setOptions(null);
                    setDepartments(null);
                    setHasDepartments(undefined);
                    setCompanySlots(null);
                  }}>
                  <NativeSelectOption value="">Choose a company…</NativeSelectOption>
                  {companies.map((c) => <NativeSelectOption key={c.id} value={String(c.id)}>{c.name}</NativeSelectOption>)}
                </NativeSelect>
              </div>
            )}

            {!student && (
              <div className="flex flex-col gap-2">
                <Label htmlFor="deploy-student">Student<RequiredMark /></Label>
                <SearchableSelect id="deploy-student" options={studentOptions} value={studentId} onChange={setStudentId}
                  disabled={companyId === null}
                  placeholder={options === null ? (companyId === null ? "Choose a company first" : "Loading…") : "Search name or Student ID"}
                  emptyText="No approved students without a company." />
                <label className="inline-flex items-center gap-2 text-xs text-muted-foreground pointer-coarse:min-h-11">
                  <input type="checkbox" className="h-4 w-4" checked={transfer} onChange={(e) => setTransfer(e.target.checked)} />
                  Also show students placed in another company (transfer)
                </label>
              </div>
            )}

            {fields.showDepartment ? (
            <div className="flex flex-col gap-2">
              <Label htmlFor="deploy-department">Department<RequiredMark /></Label>
              <NativeSelect id="deploy-department" value={departmentId} onChange={(e) => setDepartmentId(e.target.value)}
                disabled={departments === null} aria-invalid={error === CHOOSE_DEPARTMENT}>
                <NativeSelectOption value="">{departments === null ? "Loading…" : "Choose a department…"}</NativeSelectOption>
                {(departments ?? []).map((d) => (
                  <NativeSelectOption key={d.id} value={String(d.id)} disabled={d.filled >= d.slots}>
                    {d.name} · {d.filled}/{d.slots} {d.filled >= d.slots ? "(full)" : "filled"}
                  </NativeSelectOption>
                ))}
              </NativeSelect>
            </div>
            ) : (
              <div className="flex flex-col gap-3">
                {fields.note && (
                  <PlacementProblem message={fields.note} companyId={companyId} tone={fields.full ? "error" : "info"} />
                )}
                {fields.askSlots && (
                  <div className="flex flex-col gap-2">
                    <Label htmlFor="deploy-slots">How many students can this company take?<RequiredMark /></Label>
                    <Input id="deploy-slots" inputMode="numeric" className="sm:max-w-40" value={slots}
                      onChange={(e) => setSlots(e.target.value)} aria-describedby="deploy-slots-hint"
                      aria-invalid={error.startsWith("Slots")} />
                    <p id="deploy-slots-hint" className="text-xs text-muted-foreground">
                      1 to 500. You can change it later in Edit company.
                    </p>
                  </div>
                )}
              </div>
            )}

            <div className="grid gap-4 sm:grid-cols-2">
              <div className="flex flex-col gap-2">
                <Label htmlFor="deploy-at">Deployed on</Label>
                <Input id="deploy-at" type="datetime-local" value={deployedAt} max={nowLocalInput()}
                  onChange={(e) => setDeployedAt(e.target.value)} />
              </div>
              <div className="flex flex-col gap-2">
                <Label htmlFor="deploy-start">Start of training (optional)</Label>
                <Input id="deploy-start" type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} />
              </div>
            </div>

            <div className="flex flex-col gap-2">
              <Label htmlFor="deploy-reason">{isTransfer ? "Reason for the transfer (optional)" : "Note (optional)"}</Label>
              <Input id="deploy-reason" maxLength={300} value={reason} onChange={(e) => setReason(e.target.value)} />
            </div>

            {error && <PlacementProblem message={error} companyId={companyId} />}
          </DialogBody>
          <DialogFooter>
            <Button type="button" variant="ghost" onClick={() => onOpenChange(false)} disabled={saving}>Cancel</Button>
            <Button type="submit" disabled={saving || fields.full}>{saving ? "Deploying..." : "Deploy"}</Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
