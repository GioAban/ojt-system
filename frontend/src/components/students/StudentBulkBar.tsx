import { useState } from "react";
import axios from "axios";
import { Archive, ArchiveRestore, Ban, BadgeCheck, KeyRound, ListChecks, MailPlus, Pencil, UserRoundCheck, X } from "lucide-react";
import { accountStateOf, waitingVerification } from "@/lib/accountState";
import { verifyConfirmText } from "@/lib/verification";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { YEARS, courseCodeError, subjectCodeError } from "@/lib/students";
import type { BulkItemsResult, StudentRow } from "@/types/students";
import { BulkResultDialog } from "@/components/students/BulkResultDialog";
import { ConfirmDialog } from "@/components/ConfirmDialog";
import { FormField } from "@/components/forms/FormField";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { Textarea } from "@/components/ui/textarea";
import { Sheet, SheetContent, SheetDescription, SheetFooter, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";

export const BULK_MAX = 500;

type Action = "reset-password" | "disable" | "enable" | "archive" | "unarchive" | "fields" | "verify" | "resend-link";

const LABEL: Record<Action, string> = {
  "reset-password": "Reset password",
  disable: "Disable",
  enable: "Enable",
  archive: "Archive",
  unarchive: "Unarchive",
  fields: "Change course code / subject code / year",
  verify: "Verify",
  "resend-link": "Resend link",
};

const DONE: Record<Action, string> = {
  "reset-password": "reset",
  disable: "disabled",
  enable: "enabled",
  archive: "archived",
  unarchive: "restored",
  fields: "updated",
  verify: "verified",
  "resend-link": "links sent",
};

/** "DELA CRUZ, JUAN; PEÑAFLOR, MARIA and 21 more" */
function names(rows: StudentRow[]) {
  const shown = rows.slice(0, 3).map((r) => `${r.lastname}, ${r.firstname}`);
  return rows.length > 3 ? `${shown.join("; ")} and ${rows.length - 3} more` : shown.join("; ");
}

function describe(action: Action, rows: StudentRow[]) {
  const n = rows.length;
  const who = `${n} ${n === 1 ? "student" : "students"}`;
  const over = n > BULK_MAX ? ` The first ${BULK_MAX} will be changed. Run it again for the rest.` : "";
  const list = ` (${names(rows)})`;
  switch (action) {
    case "reset-password":
      return `Reset the password of ${who}${list}? They'll be signed out and set up their account again with the temporary password: Student ID + first letter of the first name + first letter of the last name, in capital letters.${over}`;
    case "disable":
      return `Disable ${who}${list}? They can't sign in until you enable them. Nothing is deleted.${over}`;
    case "enable":
      return `Enable ${who}${list}? They can sign in again.${over}`;
    case "archive":
      return `Archive ${who}${list}? They're hidden from your lists and can't sign in. You can restore them.${over}`;
    case "unarchive":
      return `Restore ${who}${list}?${over}`;
    case "resend-link":
      return `Send a new verification link to ${who}${list}? Only students waiting for email verification get one (up to 5 per email per day). The old links stop working.${over}`;
    default:
      return "";
  }
}

/**
 * Batch 16: bar ng mga bulk na gawa sa Students list. Sa phone ay nakadikit sa ibaba at nasa isang menu ang mga
 * gawa. Bawat id ay may sagot (BulkResultDialog); ang hindi akma ay "Skipped", hindi nawawala.
 */
export function StudentBulkBar({ selected, onClear, onDone }: {
  selected: StudentRow[];
  onClear: () => void;
  onDone: () => void;
}) {
  const [action, setAction] = useState<Action | null>(null);
  const [reason, setReason] = useState("");
  const [fields, setFields] = useState({ course: "", ojtSubjectCode: "", year: "" });
  const [fieldError, setFieldError] = useState("");
  const [saving, setSaving] = useState(false);
  const [result, setResult] = useState<{ title: string; doneLabel: string; data: BulkItemsResult } | null>(null);

  if (selected.length === 0 && !result) return null;

  // Batch 22: ang naghihintay ng verification sa napili (ang iba ay "Skipped" sa resulta)
  const waitingRows = selected.filter((s) => waitingVerification(accountStateOf(s)));
  const verifyText = verifyConfirmText(waitingRows.map((r) => `${r.lastname}, ${r.firstname}`), selected.length - waitingRows.length);

  async function run(a: Action) {
    setSaving(true);
    try {
      const ids = selected.slice(0, BULK_MAX).map((s) => s.id);
      const body = a === "fields" ? { ids, ...fields } : a === "disable" ? { ids, reason: reason.trim() || null } : { ids };
      const res = await api.post<BulkItemsResult>(`/coordinator/student-management/bulk/${a}`, body);
      setResult({ title: LABEL[a], doneLabel: DONE[a], data: res.data });
      if (res.data.done > 0) notify.success(`${res.data.done} ${DONE[a]}.`);
      setAction(null);
      setReason("");
      setFields({ course: "", ojtSubjectCode: "", year: "" });
      onDone();
    } catch (err) {
      const text = axios.isAxiosError(err) && err.response?.status === 429
        ? getErrorMessage(err, "Too many changes. Wait a few minutes.") : getErrorMessage(err, "Couldn't save. Please try again.");
      if (a === "fields") setFieldError(text);
      else notify.error(text);
    } finally {
      setSaving(false);
    }
  }

  const actions: { a: Action; icon: typeof KeyRound }[] = [
    { a: "reset-password", icon: KeyRound },
    { a: "disable", icon: Ban },
    { a: "enable", icon: UserRoundCheck },
    { a: "archive", icon: Archive },
    { a: "unarchive", icon: ArchiveRestore },
    { a: "fields", icon: Pencil },
  ];
  // Batch 22: kapag may naghihintay sa napili
  if (waitingRows.length > 0) actions.splice(0, 0, { a: "resend-link", icon: MailPlus });

  return (
    <>
      {selected.length > 0 && (
        <div className="fixed inset-x-0 bottom-0 z-20 border-t bg-background/95 p-3 backdrop-blur md:sticky md:bottom-2 md:mx-0 md:mt-3 md:rounded-xl md:border md:shadow-sm">
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-sm font-medium" aria-live="polite">{selected.length} selected</span>
            {waitingRows.length > 0 && (
              <Button type="button" size="sm" disabled={saving} onClick={() => setAction("verify")}>
                <BadgeCheck className="h-4 w-4" /> Verify{waitingRows.length !== selected.length ? ` ${waitingRows.length}` : ""}
              </Button>
            )}
            <div className="hidden flex-wrap gap-2 md:flex">
              {actions.map(({ a, icon: Icon }) => (
                <Button key={a} type="button" size="sm" variant="outline" disabled={saving}
                  onClick={() => { setFieldError(""); setAction(a); }}>
                  <Icon className="h-4 w-4" /> {LABEL[a]}
                </Button>
              ))}
            </div>
            <div className="md:hidden">
              <DropdownMenu>
                <DropdownMenuTrigger render={<Button type="button" size="sm" variant={waitingRows.length > 0 ? "outline" : "default"} />}>
                  <ListChecks className="h-4 w-4" /> {waitingRows.length > 0 ? "More" : "Actions"}
                </DropdownMenuTrigger>
                <DropdownMenuContent align="start">
                  {actions.map(({ a, icon: Icon }) => (
                    <DropdownMenuItem key={a} onClick={() => { setFieldError(""); setAction(a); }}>
                      <Icon className="h-4 w-4" /> {LABEL[a]}
                    </DropdownMenuItem>
                  ))}
                </DropdownMenuContent>
              </DropdownMenu>
            </div>
            <Button type="button" size="sm" variant="ghost" className="ml-auto" onClick={onClear}>
              <X className="h-4 w-4" /> <span className="hidden sm:inline">Clear selection</span>
            </Button>
          </div>
        </div>
      )}

      {action === "verify" && (
        <ConfirmDialog open title={verifyText.title} description={verifyText.body}
          confirmLabel={verifyText.action} loading={saving}
          onConfirm={() => void run("verify")} onCancel={() => setAction(null)}>
          {verifyText.names && <p className="text-sm font-medium">{verifyText.names}</p>}
          {verifyText.skipped && <p className="text-sm text-muted-foreground">{verifyText.skipped}</p>}
        </ConfirmDialog>
      )}

      {action && action !== "fields" && action !== "verify" && (
        <ConfirmDialog open title={`${LABEL[action]}?`} description={describe(action, selected)}
          confirmLabel={LABEL[action]} loading={saving}
          onConfirm={() => void run(action)} onCancel={() => { setAction(null); setReason(""); }}>
          {action === "disable" && (
            <label className="flex flex-col gap-1 text-sm">
              <span className="font-medium">Reason <span className="font-normal text-muted-foreground">(optional, shown to the students)</span></span>
              <Textarea rows={2} maxLength={300} value={reason} onChange={(e) => setReason(e.target.value)} />
            </label>
          )}
        </ConfirmDialog>
      )}

      <Sheet open={action === "fields"} onOpenChange={(o) => !o && setAction(null)}>
        <SheetContent side="right" className="w-full sm:max-w-sm">
          <SheetHeader>
            <SheetTitle>Change course code, subject code or year</SheetTitle>
            <SheetDescription>
              For {selected.length} {selected.length === 1 ? "student" : "students"}. Leave a field empty to keep it.
            </SheetDescription>
          </SheetHeader>
          <form id="bulk-fields" className="flex flex-col gap-3 px-4"
            onSubmit={(e) => {
              e.preventDefault();
              if (!fields.course.trim() && !fields.ojtSubjectCode.trim() && !fields.year) {
                setFieldError("Enter a course code, subject code or year to change.");
                return;
              }
              const codeError = courseCodeError(fields.course) ?? subjectCodeError(fields.ojtSubjectCode);
              if (codeError) {
                setFieldError(codeError);
                return;
              }
              void run("fields");
            }}>
            <FormField id="bulk-course" label="Course code" hint="e.g. BSIT">
              <Input id="bulk-course" maxLength={50} value={fields.course} autoCapitalize="characters"
                onChange={(e) => setFields({ ...fields, course: e.target.value })} />
            </FormField>
            <FormField id="bulk-subject" label="Subject code" hint="The subject code of the OJT class, e.g. C223-C224">
              <Input id="bulk-subject" maxLength={50} value={fields.ojtSubjectCode} autoCapitalize="characters"
                onChange={(e) => setFields({ ...fields, ojtSubjectCode: e.target.value })} />
            </FormField>
            <FormField id="bulk-year" label="Year">
              <NativeSelect id="bulk-year" value={fields.year} onChange={(e) => setFields({ ...fields, year: e.target.value })}>
                <NativeSelectOption value="">Keep</NativeSelectOption>
                {YEARS.map((y) => <NativeSelectOption key={y} value={y}>{y}</NativeSelectOption>)}
              </NativeSelect>
            </FormField>
            {fieldError && <p role="alert" className="text-sm text-destructive">{fieldError}</p>}
          </form>
          <SheetFooter className="border-t">
            <Button type="submit" form="bulk-fields" size="lg" className="w-full" disabled={saving}>
              {saving ? "Saving…" : `Change ${Math.min(selected.length, BULK_MAX)} students`}
            </Button>
            <Button type="button" size="lg" variant="outline" className="w-full" onClick={() => setAction(null)}>Cancel</Button>
          </SheetFooter>
        </SheetContent>
      </Sheet>

      <BulkResultDialog result={result} onClose={() => setResult(null)} />
    </>
  );
}
