import { useCallback, useEffect, useState, type ElementType } from "react";
import { Archive, CalendarClock, ClipboardCheck, Download, FileText, Loader2, Undo2, WifiOff } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { useOnRefresh } from "@/lib/refresh";
import { downloadFile } from "@/lib/download";
import { useConnection } from "@/offline/connection";
import { DashboardLayout } from "@/components/DashboardLayout";
import { RequiredHoursCard } from "@/components/settings/RequiredHoursCard";
import { VerificationCard } from "@/components/settings/VerificationCard";
import { Button } from "@/components/ui/button";
import { Switch } from "@/components/ui/switch";
import { Skeleton } from "@/components/ui/skeleton";

interface CoordinatorSettings {
  weeklyEditor: boolean;
  dtrMaker: boolean;
  evalEncoding: boolean;
  /** Batch 30: "Don't allow students to unsubmit" (naka-off sa simula) */
  unsubmitLocked: boolean;
}

interface Saved {
  settings: CoordinatorSettings;
}

type ToggleKey = "weeklyEditor" | "dtrMaker" | "evalEncoding" | "unsubmitLocked";

const URL = "/coordinator/settings";

const ROWS: { key: ToggleKey; icon: ElementType; title: string; text: string; onText?: string; offText?: string }[] = [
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
  {
    // Batch 30: baligtad ang kahulugan: naka-on = hindi puwedeng bawiin
    key: "unsubmitLocked",
    icon: Undo2,
    title: "Don't allow students to unsubmit",
    text: "When on, students can't take back work they turned in. You can still return it to them for revision. When off, they can take it back, even after you checked it, and it needs to be checked again.",
    onText: "Students can no longer unsubmit their work.",
    offText: "Students can unsubmit their work again.",
  },
];

/** Settings ng coordinator: kung alin ang nakikita ng sarili niyang students (Batch 16: wala na ang registration). */
export default function CoordinatorSettingsPage() {
  const [settings, setSettings] = useState<CoordinatorSettings | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState<string | null>(null);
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
      const custom = value ? row?.onText : row?.offText;
      notify.success(custom ?? `${row?.title ?? "Setting"} is now ${value ? "on" : "off"} for your students.`);
    } catch (err) {
      setSettings(before);
      notify.error(getErrorMessage(err, "Couldn't save the setting."));
    } finally {
      setSaving(null);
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

      <VerificationCard />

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

    </DashboardLayout>
  );
}
