import { useEffect, useState } from "react";
import { SidebarTrigger } from "@/components/ui/sidebar";
import { SemesterSwitcher } from "@/components/SemesterSwitcher";
import { NotificationBell } from "@/components/NotificationBell";
import { UserMenu } from "@/components/UserMenu";
import { ConnectionStatus } from "@/components/offline/ConnectionStatus";
import { RefreshButton } from "@/components/RefreshButton";
import { LogoTile } from "@/components/brand/Logo";
import { cn } from "@/lib/utils";

/** Petsa at oras na gumagalaw; hiwalay na component para ito lang ang nagre-render kada segundo */
function DateTime({ className }: { className?: string }) {
  const [now, setNow] = useState(() => new Date());

  useEffect(() => {
    const id = window.setInterval(() => setNow(new Date()), 1000);
    return () => window.clearInterval(id);
  }, []);

  const date = now.toLocaleDateString(undefined, {
    weekday: "short",
    month: "short",
    day: "numeric",
    year: "numeric",
  });
  const time = now.toLocaleTimeString(undefined, {
    hour: "numeric",
    minute: "2-digit",
    second: "2-digit",
  });

  return (
    <div className={cn("flex min-w-0 items-baseline gap-2 text-sm", className)}>
      <span className="hidden text-muted-foreground sm:inline">{date}</span>
      <time dateTime={now.toISOString()} className="font-semibold tabular-nums">
        {time}
      </time>
    </div>
  );
}

export function TopNav() {
  const showSemester = localStorage.getItem("role") === "COORDINATOR";

  return (
    <header className="sticky top-0 z-30 flex h-14 shrink-0 items-center justify-between gap-2 border-b bg-background px-2 sm:gap-3 sm:px-4 md:px-6">
      <div className="flex min-w-0 items-center gap-2 sm:gap-3">
        <SidebarTrigger />
        {/* Sa phone, nakatago ang sidebar: dito makikita ang logo ng system */}
        <LogoTile className="h-7 w-7 rounded-md md:hidden" title="CITE OJT System" />
        {/* Sa maliit na telepono, mas mahalaga ang semester kaysa sa orasan */}
        <DateTime className={showSemester ? "hidden sm:flex" : undefined} />
      </div>

      <div className="flex min-w-0 items-center gap-1 sm:gap-3">
        {showSemester && <SemesterSwitcher />}
        <ConnectionStatus />
        <RefreshButton />
        <NotificationBell />
        <UserMenu variant="topnav" />
      </div>
    </header>
  );
}
