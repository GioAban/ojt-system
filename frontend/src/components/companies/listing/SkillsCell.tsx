import { useEffect, useRef, useState } from "react";
import axios from "axios";
import { Pencil, Plus } from "lucide-react";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { SKILL_MAX_PER_COMPANY, companySkillsProblem } from "@/lib/skills";
import { putCompanySkills } from "@/components/companies/listing/api";
import { SkillChips } from "@/components/skills/SkillChips";
import { SkillsInput } from "@/components/skills/SkillsInput";
import { Button } from "@/components/ui/button";
import { Dialog, DialogBody, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";

interface SkillsCellProps {
  companyId: number;
  company: string;
  skills: string[];
  /** false kapag offline o naka-archive: basa lang */
  editable: boolean;
  /** "cell" = popover sa table; "phone" = dialog */
  variant: "cell" | "phone";
  onSaved: (skills: string[]) => void;
}

/**
 * Batch 14: skills ng company sa Company & department list. Bawat dagdag o alis ay sine-save agad
 * (kasama ang nakita ng user para sa 409 STALE); ibinabalik ang dati kapag pumalya.
 */
export function SkillsCell({ companyId, company, skills, editable, variant, onSaved }: SkillsCellProps) {
  const [open, setOpen] = useState(false);
  const [value, setValue] = useState(skills);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  // Ang huling nakumpirma ng server (ito ang "previous" sa susunod na save)
  const confirmed = useRef(skills);

  // Bagong datos mula sa listahan (hal. reload): sundan, maliban habang nagse-save
  const [seen, setSeen] = useState(skills);
  if (seen !== skills && !busy) {
    setSeen(skills);
    setValue(skills);
  }
  useEffect(() => {
    if (!busy) confirmed.current = skills;
  }, [skills, busy]);

  async function save(next: string[]) {
    const before = confirmed.current;
    const problem = companySkillsProblem(next, before);
    if (problem) {
      setError(problem);
      return;
    }
    setError("");
    setValue(next);
    setBusy(true);
    try {
      const res = await putCompanySkills(companyId, next, before);
      confirmed.current = res.skills;
      setValue(res.skills);
      onSaved(res.skills);
    } catch (err) {
      const data = axios.isAxiosError(err) ? err.response?.data : null;
      if (data && typeof data === "object" && (data as { code?: string }).code === "STALE") {
        const current = (data as { current?: string[] }).current ?? before;
        confirmed.current = current;
        setValue(current);
        onSaved(current);
        setError("Someone else changed these skills. Showing the latest list; add yours again if needed.");
      } else {
        setValue(before);
        setError(getErrorMessage(err, "Couldn't save the skills."));
        notify.error(getErrorMessage(err, "Couldn't save the skills."));
      }
    } finally {
      setBusy(false);
    }
  }

  const editor = (
    <div className="flex flex-col gap-2">
      <SkillsInput value={value} onChange={(next) => void save(next)} searchUrl="/coordinator/skills/search"
        placeholder="Type a skill and press Enter" invalid={Boolean(error)} collapseAfter={40} />
      <p className="text-xs text-muted-foreground" aria-live="polite">
        {busy ? "Saving…" : error ? <span className="text-destructive">{error}</span>
          : `Saved as you go. Up to ${SKILL_MAX_PER_COMPANY} skills; matching ignores spaces, dots and capital letters.`}
      </p>
    </div>
  );

  const chips = value.length > 0
    ? <SkillChips skills={value} collapseAfter={4} />
    : <span className="text-muted-foreground">—</span>;

  if (!editable) return <div className="px-2 py-1">{chips}</div>;

  if (variant === "phone") {
    return (
      <>
        <button type="button" onClick={() => setOpen(true)} aria-label={`Edit skills of ${company}`}
          className="inline-flex min-h-11 w-full items-start gap-1.5 text-left">
          <span className="min-w-0 flex-1">{chips}</span>
          <Pencil className="mt-1 h-3.5 w-3.5 shrink-0 text-muted-foreground" aria-hidden />
        </button>
        <Dialog open={open} onOpenChange={setOpen}>
          <DialogContent>
            <DialogHeader>
              <DialogTitle>Skills</DialogTitle>
              <DialogDescription>{company}. Used to match students to this company.</DialogDescription>
            </DialogHeader>
            <DialogBody>{editor}</DialogBody>
          </DialogContent>
        </Dialog>
      </>
    );
  }

  return (
    <div className="flex flex-wrap items-center gap-1 px-2 py-1">
      {value.length > 0 && <SkillChips skills={value} collapseAfter={4} />}
      <Popover open={open} onOpenChange={setOpen}>
        <PopoverTrigger render={<Button type="button" size="sm" variant="ghost" className="h-6 px-1.5 text-xs"
          aria-label={`Edit skills of ${company}`} />}>
          {value.length > 0 ? <Pencil className="h-3 w-3" /> : <><Plus className="h-3 w-3" /> Add</>}
        </PopoverTrigger>
        <PopoverContent align="start" className="w-80">
          <p className="text-sm font-medium">Skills · {company}</p>
          {editor}
        </PopoverContent>
      </Popover>
    </div>
  );
}
