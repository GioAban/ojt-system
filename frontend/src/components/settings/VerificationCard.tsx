import { useState, type ElementType } from "react";
import { Link } from "react-router-dom";
import { MailCheck, TriangleAlert, UserCheck } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { cn } from "@/lib/utils";
import { switchDialogText, switchDoneText, type VerificationMode } from "@/lib/verification";
import { useVerificationSettings } from "@/hooks/useVerificationSettings";
import { useConnection } from "@/offline/connection";
import { buttonVariants } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import {
  AlertDialog, AlertDialogAction, AlertDialogCancel, AlertDialogContent, AlertDialogDescription, AlertDialogFooter,
  AlertDialogHeader, AlertDialogTitle,
} from "@/components/ui/alert-dialog";

const MODES: { value: VerificationMode; icon: ElementType; title: string; text: string; badge?: string }[] = [
  {
    value: "EMAIL",
    icon: MailCheck,
    title: "Verify by email",
    text: "We send a link to the email they typed. Their account opens when they click it. You don't need to do anything.",
    badge: "Default",
  },
  {
    value: "MANUAL",
    icon: UserCheck,
    title: "I verify my students",
    text: "No email is sent. They wait until you verify them in Students.",
  },
];

interface ModeChange {
  mode: VerificationMode;
  moved: number;
  linksSent: number;
  linksNotSent: number;
  linksClosed: number;
}

/**
 * Batch 22: "How are your students verified?" Iisang setting (lahat ng semester): Email (default) o ikaw. Sa
 * parehong paraan ay puwede mong i-verify ang naghihintay. Ang paglipat ay hindi kailanman nag-aapruba.
 */
export function VerificationCard() {
  const { settings, error, reload } = useVerificationSettings();
  const { online } = useConnection();
  const [ask, setAsk] = useState<VerificationMode | null>(null);
  const [sendLinks, setSendLinks] = useState(true);
  const [saving, setSaving] = useState(false);

  const waiting = (settings?.waitingEmail ?? 0) + (settings?.waitingYou ?? 0);
  // Ang lilipat: sa Manual = naghihintay ng email; sa Email = naghihintay sa iyo
  const moving = ask === "MANUAL" ? settings?.waitingEmail ?? 0 : settings?.waitingYou ?? 0;
  const text = ask ? switchDialogText(ask, moving) : null;
  const limited = settings?.mail.limited === "YES";

  async function change(mode: VerificationMode) {
    setSaving(true);
    try {
      const res = await api.put<ModeChange>("/coordinator/settings/verification", { mode, sendLinks: mode === "EMAIL" && sendLinks });
      notify.success(switchDoneText(res.data));
      reload();
      setAsk(null);
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't change how students are verified."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <section className="mt-6 max-w-2xl rounded-xl border bg-card" aria-labelledby="verify-title">
      <div className="border-b px-4 py-3 sm:px-5">
        <h2 id="verify-title" className="text-base font-semibold">How are your students verified?</h2>
        <p className="text-sm text-muted-foreground">
          After an imported student sets up their account, one of these opens it. It applies to every semester.
        </p>
      </div>
      {!settings && !error && <div className="p-4 sm:p-5"><Skeleton className="h-28 w-full" /></div>}
      {error && !settings ? <p className="p-4 text-sm text-destructive sm:p-5">{getErrorMessage(error, "Couldn't load this setting.")}</p> : null}
      {settings && (
        <fieldset className="flex flex-col gap-3 p-4 sm:p-5" disabled={!online || saving}>
          <legend className="sr-only">How students are verified</legend>
          {limited && (
            <p className="flex items-start gap-2 rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-sm" role="note">
              <TriangleAlert className="mt-0.5 h-4 w-4 shrink-0 text-amber-700 dark:text-amber-300" aria-hidden />
              Email delivery is limited right now. Some students may not get the link. You can verify them yourself.
            </p>
          )}
          <div className="grid gap-2 sm:grid-cols-2">
            {MODES.map(({ value, icon: Icon, title, text: body, badge }) => {
              const checked = settings.mode === value;
              return (
                <label key={value}
                  className={cn("flex min-h-24 cursor-pointer items-start gap-3 rounded-lg border p-3 transition-colors",
                    checked ? "border-primary bg-primary/5" : "hover:bg-muted/50")}>
                  <input type="radio" name="student-verification" value={value} checked={checked}
                    className="mt-1 h-4 w-4 shrink-0 accent-primary"
                    onChange={() => {
                      if (checked) return;
                      setSendLinks(true);
                      setAsk(value);
                    }} />
                  <span className="min-w-0">
                    <span className="flex flex-wrap items-center gap-1.5 text-sm font-medium">
                      <Icon className="h-4 w-4 text-primary" aria-hidden /> {title}
                      {badge && <span className="rounded border px-1 text-[11px] font-normal text-muted-foreground">{badge}</span>}
                    </span>
                    <span className="block text-sm text-muted-foreground">{body}</span>
                  </span>
                </label>
              );
            })}
          </div>
          <p className="text-sm text-muted-foreground">In both ways you can verify a waiting student yourself.</p>
          <div className="flex flex-col gap-2 text-sm sm:flex-row sm:items-center sm:justify-between">
            <span>
              {waiting > 0
                ? `${waiting} student${waiting === 1 ? " is" : "s are"} waiting right now (all semesters).`
                : "No student is waiting right now."}
            </span>
            {waiting > 0 && (
              <Link to="/coordinator/students?account=waiting" className={cn(buttonVariants({ size: "sm", variant: "outline" }), "w-full sm:w-auto")}>
                See them
              </Link>
            )}
          </div>
        </fieldset>
      )}

      <AlertDialog open={ask !== null} onOpenChange={(next) => { if (!next && !saving) setAsk(null); }}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>{text?.title}</AlertDialogTitle>
            <AlertDialogDescription>{text?.body}</AlertDialogDescription>
          </AlertDialogHeader>
          {ask === "EMAIL" && text?.sendLinksLabel && (
            <label className="flex items-start gap-2 text-sm">
              <input type="checkbox" className="mt-0.5 h-4 w-4 accent-primary" checked={sendLinks}
                onChange={(e) => setSendLinks(e.target.checked)} />
              <span>{text.sendLinksLabel}</span>
            </label>
          )}
          {ask === "EMAIL" && limited && (
            <p className="text-sm text-muted-foreground">Email delivery is limited right now. Some students may not get the link.</p>
          )}
          <AlertDialogFooter>
            <AlertDialogCancel disabled={saving}>Cancel</AlertDialogCancel>
            <AlertDialogAction disabled={saving} onClick={() => ask && void change(ask)}>
              {saving ? "Saving…" : text?.action}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </section>
  );
}
