import type { ReactNode } from "react";
import { Link } from "react-router-dom";
import { cn } from "@/lib/utils";
import { LogoTile } from "@/components/brand/Logo";

/**
 * Pampublikong page na walang login (verify email, forgot/reset password): logo ng system, isang card, mobile first.
 * Kapareho ng login page: CITE lang ang pagkakakilanlan.
 */
export function AuthShell({
  label,
  children,
  footer,
  onPrivacy,
}: {
  label: string;
  children: ReactNode;
  footer?: ReactNode;
  /** Batch 16: buksan ang Privacy Notice sa parehong page (walang nawawalang na-type) sa halip na lumipat */
  onPrivacy?: () => void;
}) {
  return (
    <main className="flex min-h-dvh flex-col bg-muted/40">
      <div className="mx-auto w-full max-w-md flex-1 px-4 pb-6 pt-6 sm:pt-16">
        <Link to="/login" className="mb-4 flex items-center justify-center gap-2 rounded-md">
          <LogoTile className="h-8 w-8 rounded-md" />
          <span className="text-xs font-medium uppercase tracking-wide text-muted-foreground">CITE OJT System · {label}</span>
        </Link>
        <div className="rounded-2xl border bg-card p-5 shadow-sm sm:p-6">{children}</div>
        {footer && <div className="mt-4 text-center text-sm text-muted-foreground">{footer}</div>}
      </div>
      <p className="flex flex-wrap justify-center gap-x-3 gap-y-1 px-4 pb-6 text-xs text-muted-foreground">
        {onPrivacy ? (
          <button type="button" onClick={onPrivacy} className="underline underline-offset-2 hover:text-foreground">
            Privacy Notice
          </button>
        ) : (
          <a href="/privacy" className="underline underline-offset-2 hover:text-foreground">
            Privacy Notice
          </a>
        )}
        <span>© {new Date().getFullYear()} CITE OJT System</span>
      </p>
    </main>
  );
}

type Tone = "primary" | "success" | "warning" | "danger";

const TONES: Record<Tone, string> = {
  primary: "bg-primary/10 text-primary",
  success: "bg-emerald-100 text-emerald-700 dark:bg-emerald-950 dark:text-emerald-300",
  warning: "bg-amber-100 text-amber-700 dark:bg-amber-950 dark:text-amber-300",
  danger: "bg-destructive/10 text-destructive",
};

/** Malaking icon, pamagat at paliwanag; ang mga button ay nasa children */
export function StatusBlock({
  icon,
  tone = "primary",
  title,
  children,
}: {
  icon: ReactNode;
  tone?: Tone;
  title: string;
  children: ReactNode;
}) {
  return (
    <div className="flex flex-col items-center gap-3 py-2 text-center" role="status" aria-live="polite">
      <div className={cn("rounded-full p-3", TONES[tone])}>{icon}</div>
      <h1 className="text-lg font-semibold">{title}</h1>
      <div className="flex w-full flex-col gap-3 text-sm text-muted-foreground">{children}</div>
    </div>
  );
}
