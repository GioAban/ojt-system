import { type ReactNode } from "react";
import { Link } from "react-router-dom";
import { ChevronRight } from "lucide-react";
import { DashboardLayout } from "@/components/DashboardLayout";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import type { StaffRole } from "@/lib/staffProfile";

/** Batch 27: ang itaas ng Profile ng coordinator at director (pangalan, role, maikling linya) */
export function StaffTopCard({ name, role, line, email }: { name: string; role: StaffRole; line?: string | null; email: string }) {
  const initials = name.split(" ").filter(Boolean).slice(0, 2).map((w) => w[0]?.toUpperCase()).join("");
  return (
    <Card>
      <CardContent className="flex items-center gap-4">
        <div aria-hidden className="flex h-14 w-14 shrink-0 items-center justify-center rounded-full bg-primary/10 text-lg font-semibold text-primary">
          {initials || "?"}
        </div>
        <div className="min-w-0">
          <h1 className="break-words text-xl font-semibold leading-tight [overflow-wrap:anywhere]">{name}</h1>
          <div className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-1">
            <span className="rounded-full border border-primary/30 bg-primary/10 px-2.5 py-0.5 text-xs font-medium text-primary">
              {role}
            </span>
            {line && <span className="min-w-0 break-words text-sm text-muted-foreground">{line}</span>}
          </div>
          <p className="mt-1 break-all text-sm text-muted-foreground">{email}</p>
        </div>
      </CardContent>
    </Card>
  );
}

/** Mga link lang (walang inuulit na setting) */
export function MoreSettingsCard({ links }: { links: { to: string; label: string; note: string }[] }) {
  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-base">More settings</CardTitle>
      </CardHeader>
      <CardContent className="flex flex-col gap-1">
        {links.map((l) => (
          <Link key={l.to} to={l.to}
            className="-mx-2 flex items-center justify-between gap-3 rounded-lg px-2 py-2 outline-none hover:bg-muted focus-visible:ring-3 focus-visible:ring-ring/50">
            <span className="min-w-0">
              <span className="block text-sm font-medium">{l.label}</span>
              <span className="block text-xs text-muted-foreground">{l.note}</span>
            </span>
            <ChevronRight className="h-4 w-4 shrink-0 text-muted-foreground" aria-hidden />
          </Link>
        ))}
      </CardContent>
    </Card>
  );
}

/** Layout ng page: label, loading, error na may Retry, saka ang laman */
export function StaffProfileFrame({ loading, error, onRetry, children }: {
  loading: boolean; error: string; onRetry: () => void; children: ReactNode;
}) {
  return (
    <DashboardLayout>
      <p className="mb-2 text-sm font-medium text-muted-foreground">Profile</p>
      {error ? (
        <div role="alert" className="flex flex-col items-start gap-2 rounded-lg border border-destructive/30 bg-destructive/5 p-4 text-sm">
          <p className="text-destructive">{error}</p>
          <Button type="button" variant="outline" size="sm" onClick={onRetry}>Retry</Button>
        </div>
      ) : loading ? (
        <div className="flex flex-col gap-4" aria-busy="true">
          <Skeleton className="h-24 w-full" />
          <div className="grid gap-4 lg:grid-cols-[minmax(0,1fr)_minmax(0,22rem)]">
            <Skeleton className="h-56 w-full" />
            <Skeleton className="h-56 w-full" />
          </div>
        </div>
      ) : (
        children
      )}
    </DashboardLayout>
  );
}
