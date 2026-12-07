import { BadgeCheck } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { chips, type DirectoryCompany } from "@/lib/directory";
import { CardMatch } from "./MatchBadge";
import { SlotsBar } from "./SlotsBar";

/** Initials na avatar (walang logo ang company sa system) */
export function Initials({ text, size = "md" }: { text: string; size?: "md" | "lg" }) {
  return (
    <span
      aria-hidden="true"
      className={
        size === "lg"
          ? "flex h-14 w-14 shrink-0 items-center justify-center rounded-2xl bg-primary/10 text-lg font-semibold text-primary"
          : "flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-primary/10 text-sm font-semibold text-primary"
      }
    >
      {text}
    </span>
  );
}

export function PartnerBadge() {
  return (
    <Badge variant="secondary" className="gap-1">
      <BadgeCheck className="h-3.5 w-3.5" aria-hidden="true" /> Partner company
    </Badge>
  );
}

/** Buong card ay isang button na nagbubukas ng detalye */
export function CompanyCard({ company, onOpen }: { company: DirectoryCompany; onOpen: (c: DirectoryCompany) => void }) {
  const { shown, more } = chips(company.departments.map((d) => d.name));
  const sub = [company.industry, company.address].filter(Boolean).join(" · ");
  return (
    <button
      type="button"
      onClick={() => onOpen(company)}
      aria-label={`View ${company.name}`}
      className="group flex h-full w-full min-w-0 flex-col gap-4 rounded-2xl border bg-card p-4 text-left shadow-xs transition-colors hover:border-primary/40 hover:bg-accent/40 focus-visible:outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
    >
      <div className="flex min-w-0 items-start gap-3">
        <Initials text={company.initials} />
        <div className="min-w-0 flex-1">
          <p className="font-semibold leading-snug break-words [overflow-wrap:anywhere] group-hover:underline">
            {company.name}
          </p>
          {sub && <p className="mt-0.5 text-sm text-muted-foreground break-words [overflow-wrap:anywhere]">{sub}</p>}
          {company.partner && (
            <div className="mt-2">
              <PartnerBadge />
            </div>
          )}
        </div>
      </div>

      <CardMatch company={company} />

      <SlotsBar slots={company.slots} filled={company.filled} open={company.open} availability={company.availability} />

      <div className="mt-auto flex min-w-0 flex-wrap gap-1.5">
        {company.departments.length === 0 ? (
          <span className="text-xs text-muted-foreground">No departments</span>
        ) : (
          <>
            {shown.map((n) => (
              <Badge key={n} variant="outline" className="max-w-full truncate font-normal">
                {n}
              </Badge>
            ))}
            {more > 0 && (
              <Badge variant="ghost" className="font-normal text-muted-foreground">
                +{more} more
              </Badge>
            )}
          </>
        )}
      </div>
    </button>
  );
}
