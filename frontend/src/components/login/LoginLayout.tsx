import type { ReactNode } from "react";
import { BellRing, Building2, ClipboardCheck, FileText } from "lucide-react";
import { BETA } from "@/config/brand";
import { cn } from "@/lib/utils";
import { LogoTile } from "@/components/brand/Logo";

const INFO = [
  { icon: Building2, title: "Placement & hours", text: "Your company, supervisor and progress toward required hours." },
  { icon: FileText, title: "Documents & reports", text: "Requirements, weekly reports and DTR in one place." },
  { icon: ClipboardCheck, title: "Evaluations", text: "Midterm and final evaluations as they are released." },
  { icon: BellRing, title: "Updates", text: "Deadlines and announcements from your coordinator." },
];

const PROGRAMS = ["BS Information Technology (BSIT)", "BS Library and Information Science (BLIS)"];

/** Logo ng system, pangalan at Beta; ginagamit sa mobile bar at sa info panel */
function Brand({ className }: { className?: string }) {
  return (
    <div className={cn("flex items-center gap-3", className)}>
      <LogoTile className="h-10 w-10" />
      <div className="min-w-0 leading-tight">
        <p className="flex items-center gap-1.5 text-sm font-semibold">
          CITE OJT System
          {BETA.enabled && (
            <span className="rounded-full border border-amber-500/40 bg-amber-500/10 px-1.5 py-px text-[10px] font-semibold uppercase leading-4 tracking-wide text-amber-700 dark:text-amber-300">
              {BETA.label}
            </span>
          )}
        </p>
        <p className="text-xs text-muted-foreground">College of Information and Technology Education</p>
      </div>
    </div>
  );
}

/**
 * Login page, isang screen sa desktop: sa kaliwa ang maikling impormasyon ng CITE, sa kanan ang form.
 * Sa phone: maliit na bar, ang form muna (kita agad ang Sign in), saka ang impormasyon sa ibaba.
 * Walang kailangang network para ma-render (mga larawan ay same-origin at naka-precache).
 */
export function LoginLayout({ children }: { children: ReactNode }) {
  return (
    <div className="flex min-h-dvh flex-col overflow-x-clip bg-background text-foreground lg:flex-row">
      <header className="border-b px-4 py-2.5 lg:hidden">
        <Brand />
      </header>

      <main className="order-1 flex flex-1 justify-center px-4 py-6 sm:px-8 sm:py-10 lg:order-2 lg:items-center lg:px-12 lg:py-8">
        <div className="w-full max-w-sm">
          {children}
          {BETA.enabled && (
            <p className="mt-4 rounded-lg border border-amber-500/30 bg-amber-500/10 px-3 py-2 text-center text-xs text-amber-800 dark:text-amber-200">
              {BETA.loginNote}
            </p>
          )}
        </div>
      </main>

      <aside className="order-2 border-t bg-muted/40 px-4 py-8 sm:px-8 lg:order-1 lg:flex lg:w-[45%] lg:max-w-2xl lg:flex-col lg:justify-between lg:gap-8 lg:border-r 2xl:justify-center 2xl:gap-16 lg:border-t-0 lg:px-12 lg:py-10">
        <div>
          <Brand className="hidden lg:flex" />
          <h2 className="text-xl font-semibold tracking-tight lg:mt-10 lg:text-3xl">Your OJT, organized in one place.</h2>
          <p className="mt-2 max-w-md text-sm text-muted-foreground lg:text-base">
            Track your placement, hours, documents and evaluations from deployment to completion.
          </p>
          <ul className="mt-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-1 lg:gap-3.5 xl:grid-cols-2 xl:gap-5">
            {INFO.map(({ icon: Icon, title, text }) => (
              <li key={title} className="flex gap-3">
                <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-md bg-primary/10 text-primary">
                  <Icon className="h-4 w-4" aria-hidden />
                </span>
                <div className="min-w-0">
                  <p className="text-sm font-medium">{title}</p>
                  <p className="text-sm text-muted-foreground">{text}</p>
                </div>
              </li>
            ))}
          </ul>
        </div>

        <div className="mt-8 flex flex-col gap-4 text-sm lg:mt-0">
          <p className="text-muted-foreground">
            CITE prepares students for careers in computing and information science.
          </p>
          <dl className="grid gap-x-4 gap-y-2 sm:grid-cols-[auto_1fr]">
            <dt className="font-medium">Programs</dt>
            <dd className="text-muted-foreground">{PROGRAMS.join(" · ")}</dd>
            <dt className="font-medium">Contact</dt>
            <dd className="text-muted-foreground">
              <a href="mailto:cite@ucu.edu.ph" className="underline-offset-2 hover:text-foreground hover:underline">
                cite@ucu.edu.ph
              </a>{" "}
              · (075) 204 9020 local 2120
              <br />
              San Vicente West, Urdaneta City, Pangasinan
            </dd>
          </dl>
          <p className="flex flex-wrap gap-x-3 gap-y-1 border-t pt-4 text-xs text-muted-foreground">
            <a href="/privacy" className="underline underline-offset-2 hover:text-foreground">
              Privacy Notice
            </a>
            <span>© {new Date().getFullYear()} CITE OJT System</span>
          </p>
        </div>
      </aside>
    </div>
  );
}
