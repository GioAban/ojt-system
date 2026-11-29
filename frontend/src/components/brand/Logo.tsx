import { cn } from "@/lib/utils";

/** Ang envelope ng system (24×24, currentColor): madilim sa light, maliwanag sa dark */
export function Logo({ className, title }: { className?: string; title?: string }) {
  return (
    <svg
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={2.2}
      strokeLinecap="round"
      strokeLinejoin="round"
      className={cn("h-6 w-6 shrink-0", className)}
      role={title ? "img" : undefined}
      aria-label={title}
      aria-hidden={title ? undefined : true}
    >
      <rect x="2.6" y="4.4" width="18.8" height="15.2" rx="4.2" />
      <path d="M4.5 6.6 7.8 9.7c.6.5 1.3.8 2.1.8h4.2c.8 0 1.5-.3 2.1-.8l3.3-3.1" />
    </svg>
  );
}

/** Ang logo sa loob ng bilugang parisukat (sidebar, login, mobile bar); kapareho ng PWA icon */
export function LogoTile({ className, title }: { className?: string; title?: string }) {
  return (
    <span
      className={cn(
        "flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-primary text-primary-foreground",
        className,
      )}
      role={title ? "img" : undefined}
      aria-label={title}
    >
      <Logo className="h-[62%] w-[62%]" />
    </span>
  );
}
