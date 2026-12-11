import { cn } from "@/lib/utils";

/**
 * Batch 38: bilog na profile photo; kapag wala (o hindi makuha, o offline), ang initials gaya ng dati.
 * Ang `label` ay para sa screen reader kapag walang katabing pangalan; kapag mayroon, decorative ito.
 */
export function PhotoAvatar({ url, initials, label, className }: {
  url: string | null;
  initials: string;
  label?: string;
  className?: string;
}) {
  return (
    <span className={cn("relative inline-flex shrink-0 items-center justify-center overflow-hidden rounded-full bg-muted font-medium text-muted-foreground select-none", className)}
      role={label ? "img" : undefined} aria-label={label} aria-hidden={label ? undefined : true}>
      {url ? <img src={url} alt="" className="h-full w-full object-cover" draggable={false} /> : initials}
    </span>
  );
}
