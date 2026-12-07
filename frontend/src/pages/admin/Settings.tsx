import { WifiOff } from "lucide-react";
import { useConnection } from "@/offline/connection";
import { DashboardLayout } from "@/components/DashboardLayout";
import { PrivacyNoticeCard } from "@/components/settings/PrivacyNoticeCard";

/** Batch 23: Settings ng director. Isang card lang: Privacy notice (contact at retention). */
export default function DirectorSettingsPage() {
  const { online } = useConnection();
  return (
    <DashboardLayout>
      <h1 className="text-2xl font-bold tracking-tight">Settings</h1>
      <p className="mt-1 text-sm text-muted-foreground">These apply to the whole system.</p>
      {!online && (
        <p className="mt-4 flex max-w-2xl items-center gap-2 rounded-lg border bg-muted/50 px-4 py-2 text-sm text-muted-foreground">
          <WifiOff className="h-4 w-4 shrink-0" /> You're offline. Settings can be changed when you're back online.
        </p>
      )}
      <PrivacyNoticeCard />
    </DashboardLayout>
  );
}
