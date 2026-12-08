import { useEffect, type ReactNode } from "react";
import { SidebarProvider, SidebarInset } from "@/components/ui/sidebar";
import { AppSidebar } from "@/components/AppSidebar";
import { TopNav } from "@/components/TopNav";
import { OfflineBanner } from "@/components/offline/OfflineBanner";
import { ArchivedSemesterBanner } from "@/components/ArchivedSemesterBanner";
import { cn } from "@/lib/utils";
import { useEventStream } from "@/lib/eventStream";
import { startUploadQueue } from "@/offline/uploadQueue";

interface DashboardLayoutProps {
  children: ReactNode;
  wide?: boolean;
}

export function DashboardLayout({
  children,
  wide = false,
}: DashboardLayoutProps) {
  // Real-time na abiso habang naka-login (iisang koneksyon kahit lumipat ng page)
  useEventStream();
  // Student: i-upload ang mga file na naitabi habang offline, pagbalik ng koneksyon
  useEffect(() => {
    if (localStorage.getItem("role") === "STUDENT") startUploadQueue();
  }, []);
  return (
    <SidebarProvider>
      <AppSidebar />
      <SidebarInset className="min-w-0 overflow-x-clip bg-muted/30">
        <TopNav />
        <OfflineBanner />
        {/* Batch 24: read-only kapag naka-archive ang semester */}
        <ArchivedSemesterBanner />
        <main className={cn("min-w-0 flex-1 px-4 py-5 sm:p-6", wide ? "md:p-4" : "md:p-8")}>
          <div
            className={cn("mx-auto min-w-0", wide ? "max-w-none" : "max-w-8xl")}
          >
            {children}
          </div>
        </main>
      </SidebarInset>
    </SidebarProvider>
  );
}
