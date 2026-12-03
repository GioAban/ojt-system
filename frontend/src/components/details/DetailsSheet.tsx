import type { ReactNode } from "react";
import { cn } from "@/lib/utils";
import { Sheet, SheetContent, SheetDescription, SheetFooter, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { Skeleton } from "@/components/ui/skeleton";

/**
 * Batch 14: iisang anyo ng "View more data": sheet sa kanan (desktop) o mula sa ibaba (phone), may pamagat,
 * mga seksiyon ng field at ang mga aksiyon sa ibaba (gaya ng sa card).
 */
export function DetailsSheet({ open, onOpenChange, title, description, loading, error, actions, children }: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  title: ReactNode;
  description?: ReactNode;
  loading?: boolean;
  error?: string;
  actions?: ReactNode;
  children?: ReactNode;
}) {
  return (
    <Sheet open={open} onOpenChange={onOpenChange}>
      <SheetContent side="right" className="flex w-full flex-col gap-0 p-0 data-[side=right]:w-full data-[side=right]:sm:max-w-lg">
        <SheetHeader className="border-b p-4 pr-12">
          <SheetTitle>{title}</SheetTitle>
          {description && <SheetDescription>{description}</SheetDescription>}
        </SheetHeader>
        <div className="flex-1 overflow-y-auto p-4">
          {loading ? (
            <div className="flex flex-col gap-3" aria-busy="true">
              {Array.from({ length: 6 }).map((_, i) => <Skeleton key={i} className="h-10 w-full" />)}
            </div>
          ) : error ? (
            <p className="text-sm text-destructive">{error}</p>
          ) : (
            <div className="flex flex-col gap-5">{children}</div>
          )}
        </div>
        {actions && <SheetFooter className="flex-row flex-wrap justify-end gap-2 border-t p-4">{actions}</SheetFooter>}
      </SheetContent>
    </Sheet>
  );
}

export function DetailsSection({ title, children, className }: { title: string; children: ReactNode; className?: string }) {
  return (
    <section className={cn("flex flex-col gap-2", className)}>
      <h3 className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">{title}</h3>
      <dl className="grid gap-x-4 gap-y-3 sm:grid-cols-2">{children}</dl>
    </section>
  );
}

/** Isang field; ang walang laman ay "—" (hindi itinatago, para makita kung ano ang kulang) */
export function DetailsField({ label, value, wide }: { label: string; value: ReactNode; wide?: boolean }) {
  const empty = value === null || value === undefined || value === "";
  return (
    <div className={cn("min-w-0", wide && "sm:col-span-2")}>
      <dt className="text-xs text-muted-foreground">{label}</dt>
      <dd className="break-words text-sm">{empty ? <span className="text-muted-foreground">—</span> : value}</dd>
    </div>
  );
}
