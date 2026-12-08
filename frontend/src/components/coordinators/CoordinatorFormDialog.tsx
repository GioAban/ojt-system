import { useState, type FormEvent } from "react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import type { Coordinator } from "@/types/coordinator";
import type { Program } from "@/types/program";
import { FormField } from "@/components/forms/FormField";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Switch } from "@/components/ui/switch";
import {
  NativeSelect,
  NativeSelectOption,
} from "@/components/ui/native-select";
import {
  Dialog,
  DialogBody,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";

interface CoordinatorFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  coordinator: Coordinator | null; // null = add, may laman = edit
  programs: Program[];
  onSaved: (message: string) => void;
}

type Field = "fullname" | "email" | "employeeNumber" | "programId" | "password";

/** Batch 24: iisang uri ng coordinator (walang Staff / Admin); FormField gaya ng ibang form */
export function CoordinatorFormDialog({
  open,
  onOpenChange,
  coordinator,
  programs,
  onSaved,
}: CoordinatorFormDialogProps) {
  const [fullname, setFullname] = useState(coordinator?.fullname ?? "");
  const [email, setEmail] = useState(coordinator?.email ?? "");
  const [employeeNumber, setEmployeeNumber] = useState(
    coordinator?.employeeNumber ?? "",
  );
  const [titles, setTitles] = useState(coordinator?.professionalTitles ?? "");
  const [programId, setProgramId] = useState(
    coordinator ? String(coordinator.programId) : "",
  );
  const [canEditSkills, setCanEditSkills] = useState(coordinator?.canEditSkills ?? false);
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [errors, setErrors] = useState<Partial<Record<Field, string>>>({});
  const [saving, setSaving] = useState(false);

  const programOptions = programs.filter(
    (p) => !p.isArchived || p.id === coordinator?.programId,
  );

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();

    const found: Partial<Record<Field, string>> = {};
    if (!fullname.trim()) found.fullname = "Enter the full name.";
    if (!email.trim()) found.email = "Enter the email.";
    if (!employeeNumber.trim()) found.employeeNumber = "Enter the employee number.";
    if (!programId) found.programId = "Select a program.";
    if (!coordinator && password.length < 8) found.password = "Use at least 8 characters.";
    setErrors(found);
    if (Object.keys(found).length > 0) return;

    setSaving(true);
    setError("");

    const payload = {
      fullname: fullname.trim(),
      email: email.trim(),
      employeeNumber: employeeNumber.trim(),
      professionalTitles: titles.trim(),
      programId: Number(programId),
      canEditSkills,
      ...(coordinator ? {} : { password }),
    };

    try {
      if (coordinator) {
        const res = await api.put<Coordinator>(
          `/coordinators/${coordinator.id}`,
          payload,
        );
        onSaved(`${res.data.fullname} was updated.`);
      } else {
        const res = await api.post<Coordinator>("/coordinators", payload);
        onSaved(`${res.data.fullname} was added.`);
      }
      onOpenChange(false);
    } catch (err) {
      setError(getErrorMessage(err, "Failed to save coordinator."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent size="2xl">
        <form onSubmit={handleSubmit} className="flex min-h-0 flex-1 flex-col">
          <DialogHeader>
            <DialogTitle>
              {coordinator ? "Edit Coordinator" : "Add Coordinator"}
            </DialogTitle>
            <DialogDescription>
              {coordinator
                ? "Update the coordinator's details. Use Reset password to change their password."
                : "Create a coordinator account. Share the password with them securely."}
            </DialogDescription>
          </DialogHeader>

          <DialogBody className="flex flex-col gap-4">
            <FormField id="coord-fullname" label="Full name" required error={errors.fullname}>
              <Input id="coord-fullname" maxLength={100} value={fullname}
                aria-invalid={errors.fullname ? true : undefined}
                onChange={(e) => setFullname(e.target.value)} />
            </FormField>

            <FormField id="coord-email" label="Email" required error={errors.email}>
              <Input id="coord-email" type="email" value={email}
                aria-invalid={errors.email ? true : undefined}
                onChange={(e) => setEmail(e.target.value)} />
            </FormField>

            <div className="grid gap-4 sm:grid-cols-2">
              <FormField id="coord-employee" label="Employee number" required error={errors.employeeNumber}>
                <Input id="coord-employee" maxLength={50} value={employeeNumber}
                  aria-invalid={errors.employeeNumber ? true : undefined}
                  onChange={(e) => setEmployeeNumber(e.target.value)} />
              </FormField>

              <FormField id="coord-titles" label="Professional titles">
                <Input id="coord-titles" maxLength={255} placeholder="e.g. LPT, MIT" value={titles}
                  onChange={(e) => setTitles(e.target.value)} />
              </FormField>
            </div>

            <FormField id="coord-program" label="Program" required error={errors.programId}>
              <div className="[&>div]:w-full">
                <NativeSelect id="coord-program" className="w-full" value={programId}
                  aria-invalid={errors.programId ? true : undefined}
                  onChange={(e) => setProgramId(e.target.value)}>
                  <NativeSelectOption value="">Select a program</NativeSelectOption>
                  {programOptions.map((p) => (
                    <NativeSelectOption key={p.id} value={String(p.id)}>
                      {p.collegeAbbreviation} · {p.abbreviation} — {p.name}
                    </NativeSelectOption>
                  ))}
                </NativeSelect>
              </div>
            </FormField>

            <div className="flex items-start justify-between gap-3 rounded-lg border px-3 py-2">
              <label htmlFor="coord-skills" className="text-sm">
                <span className="font-medium">Can rename, merge and delete skills</span>
                <span className="block text-xs text-muted-foreground">
                  In the shared skills list used by every coordinator. Everyone can still add skills.
                </span>
              </label>
              <Switch id="coord-skills" className="mt-0.5 shrink-0" checked={canEditSkills}
                onCheckedChange={setCanEditSkills} />
            </div>

            {!coordinator && (
              <FormField id="coord-password" label="Initial password" required error={errors.password}
                hint="At least 8 characters.">
                <Input id="coord-password" type="password" autoComplete="new-password" value={password}
                  aria-invalid={errors.password ? true : undefined}
                  onChange={(e) => setPassword(e.target.value)} />
              </FormField>
            )}

            {error && <p className="text-sm text-destructive">{error}</p>}
          </DialogBody>

          <DialogFooter>
            <Button
              type="button"
              variant="outline"
              onClick={() => onOpenChange(false)}
            >
              Cancel
            </Button>
            <Button type="submit" disabled={saving}>
              {saving
                ? "Saving..."
                : coordinator
                  ? "Save changes"
                  : "Add coordinator"}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
