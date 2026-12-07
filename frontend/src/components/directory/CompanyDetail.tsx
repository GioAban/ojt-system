import { Info, MapPin } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { useIsMobile } from "@/hooks/use-mobile";
import { JOIN_NOTE, MATCH_NOTE, alsoHelpful, type DirectoryCompany, type DirectoryDepartment } from "@/lib/directory";
import { Initials, PartnerBadge } from "./CompanyCard";
import { BestMatchBadge, LevelChip, RecommendedBadge, SkillList } from "./MatchBadge";
import { SlotsBar } from "./SlotsBar";

const sameList = (a: string[] | undefined, b: string[] | undefined) =>
  (a ?? []).length === (b ?? []).length && (a ?? []).every((x, i) => x === (b ?? [])[i]);

/** Ang tugma ng department: antas at Best match; ang skills ay kapag iba sa sa company lang (walang ulit-ulit) */
function DepartmentMatch({ d, company }: { d: DirectoryDepartment; company: DirectoryCompany }) {
  if (!d.matchLevel) return null;
  const own = !sameList(d.matchedSkills, company.matchedSkills);
  if (d.matchLevel === "NONE" && !d.bestMatch) return null;
  return (
    <div className="flex min-w-0 flex-col gap-1.5">
      <div className="flex flex-wrap gap-1.5">
        {d.bestMatch && <BestMatchBadge />}
        <LevelChip level={d.matchLevel} />
      </div>
      {own && <SkillList label="You have:" names={d.matchedSkills ?? []} />}
    </div>
  );
}

/** Ang tugma ng company sa student; kapag walang tugma-info, ang dating "Skills they look for" */
function Skills({ company }: { company: DirectoryCompany }) {
  if (company.skills.length === 0) return null;
  const matched = company.matchedSkills;
  if (!matched) {
    return (
      <section aria-labelledby="dir-skills">
        <h3 id="dir-skills" className="mb-2 text-sm font-semibold">Skills they look for</h3>
        <div className="flex flex-wrap gap-1.5">
          {company.skills.map((s) => (
            <Badge key={s} variant="outline" className="font-normal">{s}</Badge>
          ))}
        </div>
      </section>
    );
  }
  const helpful = alsoHelpful(company);
  return (
    <section aria-labelledby="dir-skills" className="flex flex-col gap-3">
      <h3 id="dir-skills" className="text-sm font-semibold">Skills</h3>
      {company.matchLevel && company.matchLevel !== "NONE" && (
        <div className="flex flex-wrap gap-1.5">
          {company.recommended && <RecommendedBadge />}
          <LevelChip level={company.matchLevel} />
        </div>
      )}
      <SkillList label="You have:" names={matched} />
      {helpful.length > 0 && (
        <div className="flex min-w-0 flex-col gap-1.5">
          <p className="text-xs text-muted-foreground">Also helpful</p>
          <div className="flex flex-wrap gap-1.5">
            {helpful.map((s) => (
              <Badge key={s} variant="outline" className="font-normal">{s}</Badge>
            ))}
          </div>
        </div>
      )}
      <p className="text-xs text-muted-foreground">{MATCH_NOTE}</p>
    </section>
  );
}

function Body({ company }: { company: DirectoryCompany }) {
  return (
    <div className="flex min-w-0 flex-col gap-5">
      {(company.address || company.location) && (
        <section aria-labelledby="dir-where" className="flex min-w-0 gap-2 text-sm">
          <h3 id="dir-where" className="sr-only">Address</h3>
          <MapPin className="mt-0.5 h-4 w-4 shrink-0 text-muted-foreground" aria-hidden="true" />
          <div className="min-w-0 break-words [overflow-wrap:anywhere]">
            {company.address && <p>{company.address}</p>}
            {company.location && <p className="text-muted-foreground">{company.location}</p>}
          </div>
        </section>
      )}

      {company.description && (
        <section aria-labelledby="dir-about">
          <h3 id="dir-about" className="mb-1 text-sm font-semibold">About</h3>
          <p className="text-sm whitespace-pre-line text-muted-foreground break-words [overflow-wrap:anywhere]">
            {company.description}
          </p>
        </section>
      )}

      <section aria-labelledby="dir-slots">
        <h3 id="dir-slots" className="mb-2 text-sm font-semibold">Slots</h3>
        <SlotsBar slots={company.slots} filled={company.filled} open={company.open} availability={company.availability} />
      </section>

      <Skills company={company} />

      <section aria-labelledby="dir-depts">
        <h3 id="dir-depts" className="mb-2 text-sm font-semibold">Departments</h3>
        {company.departments.length === 0 ? (
          <p className="text-sm text-muted-foreground">No departments. The slots above are for the whole company.</p>
        ) : (
          <ul className="flex flex-col divide-y rounded-xl border">
            {company.departments.map((d) => (
              <li key={d.id} className="flex min-w-0 flex-col gap-2 p-3">
                <p className="text-sm font-medium break-words [overflow-wrap:anywhere]">{d.name}</p>
                <SlotsBar slots={d.slots} filled={d.filled} open={d.open} availability={d.availability} compact />
                <DepartmentMatch d={d} company={company} />
              </li>
            ))}
          </ul>
        )}
      </section>

      <p className="flex gap-2 rounded-xl bg-muted/60 p-3 text-sm">
        <Info className="mt-0.5 h-4 w-4 shrink-0 text-muted-foreground" aria-hidden="true" />
        <span>{JOIN_NOTE}</span>
      </p>
    </div>
  );
}

function Subtitle({ company }: { company: DirectoryCompany }) {
  return (
    <span className="flex flex-wrap items-center gap-2">
      <span>{company.industry ?? "Company"}</span>
      {company.partner && <PartnerBadge />}
    </span>
  );
}

/** Sheet sa ibaba sa phone, Dialog sa desktop. Walang button maliban sa Close. */
export function CompanyDetail({ company, onClose }: { company: DirectoryCompany | null; onClose: () => void }) {
  const mobile = useIsMobile();
  const open = company !== null;
  if (mobile) {
    return (
      <Sheet open={open} onOpenChange={(o) => !o && onClose()}>
        <SheetContent side="bottom" className="max-h-[90dvh] gap-0 overflow-y-auto rounded-t-2xl">
          {company && (
            <>
              <SheetHeader className="flex-row items-start gap-3 pr-12">
                <Initials text={company.initials} size="lg" />
                <div className="min-w-0">
                  <SheetTitle className="text-lg break-words [overflow-wrap:anywhere]">{company.name}</SheetTitle>
                  <SheetDescription render={<div />}>
                    <Subtitle company={company} />
                  </SheetDescription>
                </div>
              </SheetHeader>
              <div className="px-4 pb-6">
                <Body company={company} />
              </div>
            </>
          )}
        </SheetContent>
      </Sheet>
    );
  }
  return (
    <Dialog open={open} onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="max-h-[85dvh] overflow-y-auto sm:max-w-xl">
        {company && (
          <>
            <DialogHeader className="flex-row items-start gap-3 pr-8 text-left">
              <Initials text={company.initials} size="lg" />
              <div className="min-w-0">
                <DialogTitle className="text-lg break-words [overflow-wrap:anywhere]">{company.name}</DialogTitle>
                <DialogDescription render={<div />}>
                  <Subtitle company={company} />
                </DialogDescription>
              </div>
            </DialogHeader>
            <Body company={company} />
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}
