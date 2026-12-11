import { useEffect, useState } from "react";
import { Archive, ArchiveRestore, Ban, BadgeCheck, History, KeyRound, Mail, MailPlus, TriangleAlert, UserRoundPlus, UserRoundCheck } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { accountStateOf, daysLeft } from "@/lib/accountState";
import { formatDateTime } from "@/lib/dates";
import { editedDetail } from "@/lib/accountHistory";
import type { AccountEvent, AccountResult, StudentRow } from "@/types/students";
import { AccountStateBadge } from "@/components/students/AccountStateBadge";
import { CredentialsCard } from "@/components/students/CredentialsCard";
import { ConfirmDialog } from "@/components/ConfirmDialog";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { Input } from "@/components/ui/input";
import { FormField } from "@/components/forms/FormField";
import { maskEmail, verifyConfirmText } from "@/lib/verification";

const BASE = "/coordinator/student-management";

const EVENT_LABEL: Record<string, string> = {
  IMPORTED: "Imported from a class list",
  SETUP_COMPLETED: "Set up their account",
  PASSWORD_RESET: "Password reset",
  LOGIN_GIVEN: "Login given",
  TEMPORARY_PASSWORD_EXPIRED: "Tried an expired temporary password",
  DISABLED: "Disabled",
  ENABLED: "Enabled",
  ARCHIVED: "Archived",
  UNARCHIVED: "Restored from archive",
  EDITED: "Edited",
  COURSE_CODE_CHANGED: "Changed their course",
  EMAIL_CONFIRMED: "Confirmed their email",
  RECORD_FROM_REGISTRATION: "Created from a registration",
  // Batch 22
  VERIFY_LINK_SENT: "Verification link sent",
  VERIFY_RESENT: "Verification link sent again",
  VERIFY_LINK_FAILED: "Email couldn't be sent",
  EMAIL_VERIFIED: "Verified by email",
  VERIFIED_MANUALLY: "Verified by coordinator",
  VERIFY_EMAIL_CHANGED: "Email changed while waiting",
  VERIFY_NOT_ME: "Someone said the email isn't theirs",
  VERIFY_MODE_SWITCHED: "Verification setting changed",
  // Batch 38
  PHOTO_SET: "Added or changed their profile photo",
  PHOTO_REMOVED: "Removed their profile photo",
  PHOTO_REMOVED_BY_COORDINATOR: "Profile photo removed by coordinator",
};

/** Mga inisyal para sa paliwanag ("Student ID + J + D"), hindi ang password */
function initials(s: StudentRow) {
  const first = (v: string) => Array.from(v.normalize("NFD").replace(/\p{Mn}/gu, "").toUpperCase()).find((c) => /\p{L}/u.test(c)) ?? "";
  return `Student ID + ${first(s.firstname)} + ${first(s.lastname)}`;
}

type Confirm = null | "reset" | "give" | "disable" | "archive" | "unarchive" | "verify" | "resend" | "email";

/**
 * Batch 16: ang Account section ng drawer (phone at desktop): badge, kalagayan, mga gawa (Reset password o Give
 * login, Disable/Enable, Archive/Restore) at ang huling 20 pangyayari. Walang password na ipinapakita kailanman.
 */
export function AccountPanel({ student, onRowChange }: { student: StudentRow; onRowChange: (row: StudentRow) => void }) {
  const [confirm, setConfirm] = useState<Confirm>(null);
  const [reason, setReason] = useState("");
  const [saving, setSaving] = useState(false);
  const [result, setResult] = useState<AccountResult | null>(null);
  const [events, setEvents] = useState<AccountEvent[] | null>(null);
  const [eventsFor, setEventsFor] = useState<number | null>(null);
  const [version, setVersion] = useState(0);

  const state = accountStateOf(student);
  const name = `${student.firstname} ${student.lastname}`.trim();
  const left = daysLeft(student.passwordExpiresAt);
  const noLogin = state === "NOT_REGISTERED";
  // Batch 22: tapos na ang setup, naghihintay ng verification
  const waiting = state === "VERIFY_EMAIL" || state === "AWAITING_APPROVAL";
  const v = student.verification ?? null;
  const [newEmail, setNewEmail] = useState("");
  const [sendLink, setSendLink] = useState(true);
  const [emailError, setEmailError] = useState("");

  useEffect(() => {
    let cancelled = false;
    api.get<AccountEvent[]>(`${BASE}/${student.id}/account-events`)
      .then((res) => { if (!cancelled) { setEvents(res.data); setEventsFor(student.id); } })
      .catch(() => { if (!cancelled) { setEvents([]); setEventsFor(student.id); } });
    return () => { cancelled = true; };
  }, [student.id, version]);

  async function refreshRow() {
    const row = await api.get<{ student: StudentRow }>(`${BASE}/${student.id}`);
    onRowChange(row.data.student);
  }

  async function run(action: Exclude<Confirm, null>) {
    if (action === "email" && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(newEmail.trim())) {
      setEmailError("Email doesn't look right (example: juan@gmail.com).");
      return;
    }
    setSaving(true);
    try {
      if (action === "verify") {
        await api.post(`${BASE}/${student.id}/verify`);
        await refreshRow();
        notify.success(`${name} is verified and can sign in.`);
      } else if (action === "resend") {
        await api.post(`${BASE}/${student.id}/verify-link`);
        await refreshRow();
        notify.success(`A new link was sent to ${maskEmail(student.email)}.`);
      } else if (action === "email") {
        const res = await api.patch<{ email: string; linkSent: boolean }>(`${BASE}/${student.id}/verify-email`,
          { email: newEmail.trim(), sendLink: state === "VERIFY_EMAIL" && sendLink });
        await refreshRow();
        notify.success(res.data.linkSent ? `Email changed. A new link was sent to ${res.data.email}.` : "Email changed.");
        setNewEmail("");
      } else if (action === "reset" || action === "give") {
        const res = await api.post<AccountResult>(`${BASE}/${student.id}/${action === "reset" ? "reset-password" : "create-account"}`, {});
        setResult(res.data);
        const row = await api.get<{ student: StudentRow }>(`${BASE}/${student.id}`);
        onRowChange(row.data.student);
        notify.success(action === "reset" ? "Password reset." : "Login given.");
      } else if (action === "disable") {
        const res = await api.post<StudentRow>(`${BASE}/${student.id}/disable`, { reason: reason.trim() || null });
        onRowChange(res.data);
        notify.success(`${name} is disabled.`);
      } else {
        const res = await api.patch<StudentRow>(`${BASE}/${student.id}/archive`, null, { params: { archived: action === "archive" } });
        onRowChange(res.data);
        notify.success(action === "archive" ? `${name} is archived.` : `${name} is restored.`);
      }
      setConfirm(null);
      setReason("");
      setVersion((v) => v + 1);
    } catch (err) {
      const text = getErrorMessage(err, "Couldn't save. Please try again.");
      if (action === "email") setEmailError(text);
      else notify.error(text);
    } finally {
      setSaving(false);
    }
  }

  async function enable() {
    setSaving(true);
    try {
      const res = await api.post<StudentRow>(`${BASE}/${student.id}/enable`);
      onRowChange(res.data);
      setVersion((v) => v + 1);
      notify.success(`${name} can sign in again.`);
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't enable the account."));
    } finally {
      setSaving(false);
    }
  }

  const status = student.archived ? "Archived: hidden from lists and can't sign in."
    : state === "DISABLED" ? `Disabled${student.disabledReason ? `: ${student.disabledReason}` : "."}`
      : state === "REGISTERED" ? (student.setupCompletedAt ? `Set up on ${formatDateTime(student.setupCompletedAt)}.` : "Can sign in.")
        : state === "IMPORTED" || state === "TEMPORARY" ? `Temporary password${left !== null ? ` · ${left} ${left === 1 ? "day" : "days"} left` : ""}.`
          : state === "EXPIRED" ? "The temporary password expired. Reset the password to give a new one."
            : state === "VERIFY_EMAIL" ? `Set up${student.setupCompletedAt ? ` on ${formatDateTime(student.setupCompletedAt)}` : ""}. Waiting for them to open the link in their email.`
              : state === "AWAITING_APPROVAL" ? `Set up${student.setupCompletedAt ? ` on ${formatDateTime(student.setupCompletedAt)}` : ""}. Waiting for you to verify them.`
                : "No login yet.";
  const verifyText = verifyConfirmText([`${student.lastname}, ${student.firstname}`], 0);

  const dialogs: Record<Exclude<Confirm, null>, { title: string; description: string; label: string }> = {
    reset: {
      title: `Reset ${name}'s password?`,
      description: `They'll sign in with the temporary password (${initials(student)}) and choose a new one. They'll be signed out now.`,
      label: "Reset password",
    },
    give: {
      title: `Give ${name} a login?`,
      description: `They'll sign in with their Student ID and the temporary password (${initials(student)}), then set up their account. It works for 30 days.`,
      label: "Give login",
    },
    disable: {
      title: `Disable ${name}?`,
      description: "They can't sign in until you enable them. Nothing is deleted.",
      label: "Disable",
    },
    archive: {
      title: `Archive ${name}?`,
      description: "They're hidden from your lists and can't sign in. You can restore them any time.",
      label: "Archive",
    },
    unarchive: {
      title: `Restore ${name}?`,
      description: "They show in your lists again and can sign in if they have a login.",
      label: "Restore",
    },
    verify: { title: verifyText.title, description: verifyText.body, label: "Verify" },
    resend: {
      title: `Send a new link to ${name}?`,
      description: `We'll email a new verification link to ${maskEmail(student.email)}. The old link stops working. Up to 5 per email per day.`,
      label: "Send link",
    },
    email: {
      title: `Change ${name}'s email?`,
      description: "Use this when the student typed the wrong email. The old link stops working, and the new email isn't confirmed until they open a link.",
      label: "Change email",
    },
  };

  return (
    <section className="border-t pt-4">
      <h3 className="mb-1 flex flex-wrap items-center gap-2 text-sm font-semibold">
        Account
        <AccountStateBadge state={state} showRegistered />
      </h3>
      <p className="mb-3 text-xs text-muted-foreground">{status}</p>
      {result && (
        <div className="mb-3"><CredentialsCard result={result} onDone={() => setResult(null)} /></div>
      )}
      {/* Batch 22: ang pag-verify pagkatapos ng setup */}
      {waiting && !student.archived && (
        <div className="mb-3 flex flex-col gap-2 rounded-lg border p-3">
          {state === "VERIFY_EMAIL" && (
            <p className="flex items-start gap-1.5 text-xs text-muted-foreground">
              <Mail className="mt-0.5 h-3.5 w-3.5 shrink-0" aria-hidden />
              {v?.linkSentAt ? `Link sent to ${maskEmail(student.email)} on ${formatDateTime(v.linkSentAt)}.` : `No link sent yet to ${maskEmail(student.email)}.`}
            </p>
          )}
          {v?.linkProblem && (
            <p className="flex items-start gap-1.5 text-xs font-medium text-destructive">
              <TriangleAlert className="mt-0.5 h-3.5 w-3.5 shrink-0" aria-hidden />
              {v.linkProblem === "NOT_SENT" ? "The email couldn't be sent." : "Someone said this email isn't theirs. Check it or verify them yourself."}
            </p>
          )}
          <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap">
            <Button type="button" size="sm" disabled={saving} onClick={() => setConfirm("verify")}>
              <BadgeCheck className="h-4 w-4" /> Verify now
            </Button>
            {state === "VERIFY_EMAIL" && (
              <Button type="button" size="sm" variant="outline" disabled={saving} onClick={() => setConfirm("resend")}>
                <MailPlus className="h-4 w-4" /> Resend link
              </Button>
            )}
            <Button type="button" size="sm" variant="outline" disabled={saving}
              onClick={() => { setEmailError(""); setNewEmail(""); setSendLink(true); setConfirm("email"); }}>
              <Mail className="h-4 w-4" /> Change email
            </Button>
          </div>
        </div>
      )}
      {v?.status === "VERIFIED" && v.verifiedAt && (
        <p className="mb-3 flex items-center gap-1.5 text-xs text-muted-foreground">
          <BadgeCheck className="h-3.5 w-3.5 text-emerald-600" aria-hidden />
          Verified on {formatDateTime(v.verifiedAt)}{v.verifiedBy ? ` · ${v.verifiedBy === "Email" ? "by email" : v.verifiedBy === "You" ? "by you" : `by ${v.verifiedBy}`}` : ""}
        </p>
      )}
      <div className="flex flex-wrap gap-2">
        {!student.archived && (noLogin ? (
          <Button type="button" size="sm" disabled={saving} onClick={() => setConfirm("give")}>
            <UserRoundPlus className="h-4 w-4" /> Give login
          </Button>
        ) : (
          <Button type="button" size="sm" variant="outline" disabled={saving} onClick={() => setConfirm("reset")}>
            <KeyRound className="h-4 w-4" /> Reset password
          </Button>
        ))}
        {state === "DISABLED" ? (
          <Button type="button" size="sm" variant="outline" disabled={saving} onClick={() => void enable()}>
            <UserRoundCheck className="h-4 w-4" /> Enable
          </Button>
        ) : (
          <Button type="button" size="sm" variant="outline" disabled={saving} onClick={() => setConfirm("disable")}>
            <Ban className="h-4 w-4" /> Disable
          </Button>
        )}
        <Button type="button" size="sm" variant="outline" disabled={saving}
          onClick={() => setConfirm(student.archived ? "unarchive" : "archive")}>
          {student.archived ? <><ArchiveRestore className="h-4 w-4" /> Restore</> : <><Archive className="h-4 w-4" /> Archive</>}
        </Button>
      </div>

      <div className="mt-4">
        <h4 className="mb-1 flex items-center gap-1.5 text-xs font-semibold text-muted-foreground">
          <History className="h-3.5 w-3.5" aria-hidden /> Account history
        </h4>
        {events === null || eventsFor !== student.id ? (
          <p className="text-xs text-muted-foreground">Loading…</p>
        ) : events.length === 0 ? (
          <p className="text-xs text-muted-foreground">Nothing yet.</p>
        ) : (
          <ol className="flex flex-col gap-1.5">
            {events.map((e, i) => (
              <li key={i} className="text-xs">
                <span className="font-medium">{EVENT_LABEL[e.type] ?? e.type}</span>
                {e.detail && e.type !== "EDITED" && <span className="text-muted-foreground">: {e.detail}</span>}
                {e.type === "EDITED" && e.detail && <span className="text-muted-foreground"> ({editedDetail(e.detail)})</span>}
                <span className="block text-muted-foreground">
                  {formatDateTime(e.at)} · {e.actor}{e.bulk ? " · bulk" : ""}
                </span>
              </li>
            ))}
          </ol>
        )}
      </div>

      {confirm && (
        <ConfirmDialog
          open
          title={dialogs[confirm].title}
          description={dialogs[confirm].description}
          confirmLabel={dialogs[confirm].label}
          loading={saving}
          onConfirm={() => void run(confirm)}
          onCancel={() => { setConfirm(null); setReason(""); }}
        >
          {confirm === "email" && (
            <div className="flex flex-col gap-2">
              <FormField id="verify-new-email" label="New email" required error={emailError}>
                <Input id="verify-new-email" type="email" inputMode="email" maxLength={255} value={newEmail} autoFocus
                  onChange={(e) => { setNewEmail(e.target.value); setEmailError(""); }} aria-invalid={emailError ? true : undefined} />
              </FormField>
              {state === "VERIFY_EMAIL" && (
                <label className="flex items-start gap-2 text-sm">
                  <input type="checkbox" className="mt-0.5 h-4 w-4 accent-primary" checked={sendLink}
                    onChange={(e) => setSendLink(e.target.checked)} />
                  <span>Send a new link to this email</span>
                </label>
              )}
            </div>
          )}
          {confirm === "disable" && (
            <label className="flex flex-col gap-1 text-sm">
              <span className="font-medium">Reason <span className="font-normal text-muted-foreground">(optional, shown to the student)</span></span>
              <Textarea rows={2} maxLength={300} value={reason} onChange={(e) => setReason(e.target.value)} />
            </label>
          )}
        </ConfirmDialog>
      )}
    </section>
  );
}
