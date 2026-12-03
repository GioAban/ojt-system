import { useCallback, useEffect, useState, type ElementType } from "react";
import { Archive, CalendarClock, ClipboardCheck, Download, FileText, Loader2, MailCheck, UserCheck, WifiOff } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { useOnRefresh } from "@/lib/refresh";
import { downloadFile } from "@/lib/download";
import { useConnection } from "@/offline/connection";
import { cn } from "@/lib/utils";
import { DashboardLayout } from "@/components/DashboardLayout";
import { RequiredHoursCard } from "@/components/settings/RequiredHoursCard";
import { Button } from "@/components/ui/button";
import { Switch } from "@/components/ui/switch";
import { Skeleton } from "@/components/ui/skeleton";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";

type Verification = "EMAIL" | "MANUAL";

interface CoordinatorSettings {
  weeklyEditor: boolean;
  dtrMaker: boolean;
  evalEncoding: boolean;
  registrationVerification: Verification;
  /** Ilan ang naghihintay pang ma-verify (lahat ng semester) */
  waitingRegistrations: number;
}

interface ModeChange {
  mode: Verification;
  waiting: number;
  linksSent: number;
  linksNotSent: number;
}

interface Saved {
  settings: CoordinatorSettings;
  modeChange: ModeChange | null;
}

type ToggleKey = "weeklyEditor" | "dtrMaker" | "evalEncoding";

const URL = "/coordinator/settings";

const ROWS: { key: ToggleKey; icon: ElementType; title: string; text: string }[] = [
  {
    key: "weeklyEditor",
    icon: FileText,
    title: "Online weekly report editor",
    text: "Students write their weekly report in the system. When off, they only upload the signed report.",
  },
  {
    key: "dtrMaker",
    icon: CalendarClock,
    title: "Online DTR maker",
    text: "Students fill in their daily time record in the system. When off, they only upload the signed DTR.",
  },
  {
    key: "evalEncoding",
    icon: ClipboardCheck,
    title: "Evaluation score encoding",
    text: "Students type the scores from their Midterm and Final evaluation. When off, they only upload the signed copy and you encode the scores.",
  },
];

const MODES: { value: Verification; icon: ElementType; title: string; text: string }[] = [
  {
    value: "EMAIL",
    icon: MailCheck,
    title: "Email link (recommended)",
    text: "Students verify their email by opening the link we send. Their account is created when they do.",
  },
  {
    value: "MANUAL",
    icon: UserCheck,
    title: "I verify each student",
    text: "No email is sent. You check each registration in Students → Registrations and verify it.",
  },
];

/** Settings ng coordinator: kung alin ang nakikita ng sarili niyang students, at kung paano vine-verify ang registration. */
export default function CoordinatorSettingsPage() {
  const [settings, setSettings] = useState<CoordinatorSettings | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState<string | null>(null);
  const [askMode, setAskMode] = useState<Verification | null>(null);
  const [sendLinks, setSendLinks] = useState(true);
  const [backingUp, setBackingUp] = useState(false);
  const { online } = useConnection();

  const load = useCallback(() => {
    api
      .get<CoordinatorSettings>(URL)
      .then((res) => {
        setSettings(res.data);
        setError(null);
      })
      .catch((err) => setError(getErrorMessage(err, "Couldn't load your settings.")));
  }, []);

  useEffect(() => {
    load();
  }, [load]);
  useOnRefresh(load);

  async function change(key: ToggleKey, value: boolean) {
    if (!settings) return;
    const before = settings;
    setSettings({ ...settings, [key]: value }); // makikita agad; ibinabalik kapag pumalya
    setSaving(key);
    try {
      const res = await api.put<Saved>(URL, { [key]: value });
      setSettings(res.data.settings);
      const row = ROWS.find((r) => r.key === key);
      notify.success(`${row?.title ?? "Setting"} is now ${value ? "on" : "off"} for your students.`);
    } catch (err) {
      setSettings(before);
      notify.error(getErrorMessage(err, "Couldn't save the setting."));
    } finally {
      setSaving(null);
    }
  }

  async function changeMode(mode: Verification) {
    setSaving("mode");
    try {
      const res = await api.put<Saved>(URL, { registrationVerification: mode, sendLinks: mode === "EMAIL" && sendLinks });
      setSettings(res.data.settings);
      const m = res.data.modeChange;
      if (mode === "MANUAL") {
        notify.success(
          m && m.waiting > 0
            ? `You now verify registrations yourself. ${m.waiting} waiting student${m.waiting === 1 ? " is" : "s are"} ready for you in Students → Registrations.`
            : "You now verify registrations yourself. No email links will be sent.",
        );
      } else if (m && m.linksNotSent > 0) {
        notify.success(
          `Students now verify by email. We sent ${m.linksSent} link${m.linksSent === 1 ? "" : "s"}; ${m.linksNotSent} couldn't be sent yet (limit reached). Use Resend later.`,
        );
      } else {
        notify.success(
          m && m.linksSent > 0
            ? `Students now verify by email. We sent ${m.linksSent} verification link${m.linksSent === 1 ? "" : "s"}.`
            : "Students now verify by email.",
        );
      }
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't change how registrations are verified."));
    } finally {
      setSaving(null);
      setAskMode(null);
    }
  }

  async function backup() {
    setBackingUp(true);
    try {
      await downloadFile("/coordinator/backup.zip", {}, "ojt-backup.zip");
      notify.success("Your backup was downloaded.");
    } catch (err) {
      notify.error(err instanceof Error ? err.message : "Couldn't create the backup.");
    } finally {
      setBackingUp(false);
    }
  }

  const waiting = settings?.waitingRegistrations ?? 0;

  return (
    <DashboardLayout>
      <h1 className="text-2xl font-bold tracking-tight">Settings</h1>
      <p className="mt-1 text-sm text-muted-foreground">These apply to your own students, in every semester.</p>

      {!online && (
        <p className="mt-4 flex max-w-2xl items-center gap-2 rounded-lg border bg-muted/50 px-4 py-2 text-sm text-muted-foreground">
          <WifiOff className="h-4 w-4 shrink-0" /> You're offline. Settings can be changed when you're back online.
        </p>
      )}

      {error && !settings && <p className="mt-6 text-sm text-destructive">{error}</p>}

      <section className="mt-6 max-w-2xl rounded-xl border bg-card">
        <div className="border-b px-4 py-3 sm:px-5">
          <h2 className="text-base font-semibold">What students can use</h2>
          <p className="text-sm text-muted-foreground">
            Turning something off hides it and blocks it for your students. Nothing is deleted: turn it back on and
            their drafts and scores are there again.
          </p>
        </div>

        {!settings && !error && (
          <div className="flex flex-col gap-3 p-4 sm:p-5">
            {ROWS.map((r) => <Skeleton key={r.key} className="h-14 w-full" />)}
          </div>
        )}

        {settings && (
          <ul className="divide-y">
            {ROWS.map(({ key, icon: Icon, title, text }) => {
              const id = `setting-${key}`;
              return (
                <li key={key} className="flex items-start gap-3 px-4 py-4 sm:px-5">
                  <Icon className="mt-0.5 h-5 w-5 shrink-0 text-primary" aria-hidden />
                  <div className="min-w-0 flex-1">
                    <label htmlFor={id} className="text-sm font-medium">{title}</label>
                    <p className="text-sm text-muted-foreground">{text}</p>
                  </div>
                  <Switch id={id} className="mt-0.5" checked={settings[key]}
                    disabled={!online || saving !== null}
                    onCheckedChange={(v) => void change(key, v)} />
                </li>
              );
            })}
          </ul>
        )}
      </section>

      <section className="mt-6 max-w-2xl rounded-xl border bg-card" aria-labelledby="verify-title">
        <div className="border-b px-4 py-3 sm:px-5">
          <h2 id="verify-title" className="text-base font-semibold">Student registration</h2>
          <p className="text-sm text-muted-foreground">
            How students who register with your link are verified. Only one way is used at a time.
          </p>
        </div>
        {!settings && !error && <div className="p-4 sm:p-5"><Skeleton className="h-28 w-full" /></div>}
        {settings && (
          <fieldset className="flex flex-col gap-2 p-4 sm:p-5" disabled={!online || saving !== null}>
            <legend className="sr-only">How registrations are verified</legend>
            {MODES.map(({ value, icon: Icon, title, text }) => {
              const checked = settings.registrationVerification === value;
              return (
                <label key={value}
                  className={cn(
                    "flex cursor-pointer items-start gap-3 rounded-lg border p-3 transition-colors",
                    checked ? "border-primary bg-primary/5" : "hover:bg-muted/50",
                  )}>
                  <input type="radio" name="registration-verification" value={value} checked={checked}
                    className="mt-1 h-4 w-4 shrink-0 accent-primary"
                    onChange={() => {
                      if (checked) return;
                      setSendLinks(true);
                      setAskMode(value);
                    }} />
                  <Icon className="mt-0.5 h-5 w-5 shrink-0 text-primary" aria-hidden />
                  <span className="min-w-0">
                    <span className="block text-sm font-medium">{title}</span>
                    <span className="block text-sm text-muted-foreground">{text}</span>
                  </span>
                </label>
              );
            })}
            <p className="text-xs text-muted-foreground">
              {waiting > 0
                ? `${waiting} registration${waiting === 1 ? " is" : "s are"} waiting to be verified right now.`
                : "No registration is waiting to be verified right now."}
            </p>
          </fieldset>
        )}
      </section>

      <RequiredHoursCard />

      <section className="mt-6 max-w-2xl rounded-xl border bg-card" aria-labelledby="backup-title">
        <div className="flex flex-col gap-3 px-4 py-4 sm:flex-row sm:items-start sm:px-5">
          <Archive className="mt-0.5 hidden h-5 w-5 shrink-0 text-primary sm:block" aria-hidden />
          <div className="min-w-0 flex-1">
            <h2 id="backup-title" className="text-base font-semibold">Backup my data</h2>
            <p className="text-sm text-muted-foreground">
              Download a ZIP with an Excel file of all your students' data from every semester, and a list of the files
              they uploaded (names and dates; the files themselves are not included). It contains personal data, so keep
              it safe. Contact details are not included.
            </p>
          </div>
          <Button type="button" variant="outline" className="shrink-0" disabled={!online || backingUp} onClick={() => void backup()}>
            {backingUp ? <Loader2 className="h-4 w-4 animate-spin" /> : <Download className="h-4 w-4" />}
            {backingUp ? "Preparing..." : "Download backup"}
          </Button>
        </div>
      </section>

      <AlertDialog open={askMode !== null} onOpenChange={(next) => { if (!next && saving === null) setAskMode(null); }}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>
              {askMode === "MANUAL" ? "Verify each student yourself?" : "Switch to email verification?"}
            </AlertDialogTitle>
            <AlertDialogDescription>
              {askMode === "MANUAL"
                ? `No verification email will be sent, and links already sent will stop working. ${waiting > 0 ? `The ${waiting} waiting registration${waiting === 1 ? "" : "s"} will wait for you to verify ${waiting === 1 ? "it" : "them"}.` : "New registrations will wait for you to verify them."}`
                : `Students will verify their own email with a link. ${waiting > 0 ? `${waiting} registration${waiting === 1 ? " is" : "s are"} waiting and will have 7 days to verify.` : ""}`}
            </AlertDialogDescription>
          </AlertDialogHeader>
          {askMode === "EMAIL" && waiting > 0 && (
            <label className="flex items-start gap-2 text-sm">
              <input type="checkbox" className="mt-0.5 h-4 w-4 accent-primary" checked={sendLinks}
                onChange={(e) => setSendLinks(e.target.checked)} />
              <span>Send a verification link to the {waiting} waiting student{waiting === 1 ? "" : "s"} now</span>
            </label>
          )}
          <AlertDialogFooter>
            <AlertDialogCancel disabled={saving !== null}>Cancel</AlertDialogCancel>
            <AlertDialogAction disabled={saving !== null} onClick={() => askMode && void changeMode(askMode)}>
              {saving === "mode" ? "Saving..." : askMode === "MANUAL" ? "Verify them myself" : "Use email links"}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </DashboardLayout>
  );
}
