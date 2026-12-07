import { Award, Sparkles, Target } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";
import { MATCH_LABEL, chips, type DirectoryCompany, type MatchLevel } from "@/lib/directory";

/**
 * Amendment 2: rekomendasyon ayon sa skills (hindi Apply). Laging may icon at salita, hindi kulay lang.
 * Walang ipinapakita kapag walang tugma-info (walang skills ang student o ang company).
 */
export function RecommendedBadge({ className }: { className?: string }) {
  return (
    <Badge className={cn("gap-1", className)}>
      <Sparkles className="h-3.5 w-3.5" aria-hidden="true" /> Recommended for you
    </Badge>
  );
}

/** Ang antas (Some, Good, Strong match): tahimik na chip */
export function LevelChip({ level }: { level: MatchLevel }) {
  if (level === "NONE") return null;
  return (
    <Badge variant="outline" className="gap-1 font-normal">
      <Target className="h-3.5 w-3.5 text-muted-foreground" aria-hidden="true" /> {MATCH_LABEL[level]}
    </Badge>
  );
}

export function BestMatchBadge() {
  return (
    <Badge variant="secondary" className="gap-1">
      <Award className="h-3.5 w-3.5" aria-hidden="true" /> Best match
    </Badge>
  );
}

/** Mga skill bilang chips: ang unang `max` at "+N more" */
export function SkillList({ label, names, max, quiet = false }: { label: string; names: string[]; max?: number; quiet?: boolean }) {
  const { shown, more } = max ? chips(names, max) : { shown: names, more: 0 };
  if (names.length === 0) return null;
  return (
    <div className="flex min-w-0 flex-wrap items-center gap-1.5">
      <span className="text-xs text-muted-foreground">{label}</span>
      {shown.map((n) => (
        <Badge key={n} variant={quiet ? "outline" : "secondary"} className="max-w-full truncate font-normal">
          {n}
        </Badge>
      ))}
      {more > 0 && (
        <Badge variant="ghost" className="font-normal text-muted-foreground">
          +{more} more
        </Badge>
      )}
    </div>
  );
}

/**
 * Sa card: "Recommended for you" (GOOD o STRONG at may bakante) o "Some match", saka hanggang 3 tugmang skill.
 * Ang puno na tugma ay walang Recommended (ang Full badge sa slots ang nagsasabi).
 */
export function CardMatch({ company }: { company: DirectoryCompany }) {
  const matched = company.matchedSkills ?? [];
  const badge = company.recommended ? <RecommendedBadge /> : company.matchLevel === "SOME" ? <LevelChip level="SOME" /> : null;
  if (!badge && matched.length === 0) return null;
  return (
    <div className="flex min-w-0 flex-col gap-2">
      {badge && <div>{badge}</div>}
      <SkillList label="You have:" names={matched} max={3} />
    </div>
  );
}
