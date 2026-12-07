import { describe, expect, it } from "vitest";
import {
  MATCH_NOTE,
  NO_FILTERS,
  PROFILE_SKILLS,
  SKILLS_HINT,
  alsoHelpful,
  applyFilters,
  defaultSort,
  emptyText,
  sortsFor,
  chips,
  filledPercent,
  hasFilters,
  industries,
  lastUpdated,
  slotsText,
  summary,
  type DirectoryCompany,
} from "@/lib/directory";

/** Batch 19: Companies directory (basa lang). Gawa-gawang datos. */
function co(id: number, name: string, open: number, slots: number, industry: string | null, depts: string[] = []): DirectoryCompany {
  return {
    id,
    name,
    initials: name.slice(0, 2).toUpperCase(),
    industry,
    address: "Demo City",
    location: null,
    description: null,
    skills: [],
    partner: false,
    slots,
    filled: slots - open,
    open,
    availability: slots === 0 ? "NO_SLOTS" : open === 0 ? "FULL" : "OPEN",
    departments: depts.map((d, i) => ({ id: id * 10 + i, name: d, slots: 1, filled: 0, open: 1, availability: "OPEN" })),
  };
}

const LIST = [
  co(1, "Northwind Logistics", 3, 7, "Logistics", ["IT Department", "Human Resources", "Sales", "Admin", "Ops"]),
  co(2, "Mabini Clinic", 4, 5, "Health"),
  co(3, "Harbor Bakery", 0, 2, "Food"),
  co(4, "Aurora Foods", 4, 9, "Food", ["Kitchen"]),
  co(5, "Zenith Tech", 0, 0, null),
];

describe("Companies directory", () => {
  it("sorts by open slots then name by default, and by name or slots on request", () => {
    expect(applyFilters(LIST, NO_FILTERS).map((c) => c.id)).toEqual([4, 2, 1, 3, 5]);
    expect(applyFilters(LIST, { ...NO_FILTERS, sort: "name" }).map((c) => c.name)).toEqual([
      "Aurora Foods", "Harbor Bakery", "Mabini Clinic", "Northwind Logistics", "Zenith Tech"]);
    expect(applyFilters(LIST, { ...NO_FILTERS, sort: "slots" }).map((c) => c.id)).toEqual([4, 1, 2, 3, 5]);
  });

  it("searches company and department names, and filters open slots and industry", () => {
    expect(applyFilters(LIST, { ...NO_FILTERS, search: "  human " }).map((c) => c.id)).toEqual([1]);
    expect(applyFilters(LIST, { ...NO_FILTERS, search: "BAKERY" }).map((c) => c.id)).toEqual([3]);
    expect(applyFilters(LIST, { ...NO_FILTERS, openOnly: true }).map((c) => c.id)).toEqual([4, 2, 1]);
    expect(applyFilters(LIST, { ...NO_FILTERS, industry: "Food" }).map((c) => c.id)).toEqual([4, 3]);
    expect(applyFilters(LIST, { ...NO_FILTERS, industry: "Food", openOnly: true }).map((c) => c.id)).toEqual([4]);
    expect(applyFilters(LIST, { ...NO_FILTERS, search: "nothing like this" })).toEqual([]);
    expect(hasFilters(NO_FILTERS)).toBe(false);
    expect(hasFilters({ ...NO_FILTERS, sort: "name" })).toBe(false);
    expect(hasFilters({ ...NO_FILTERS, openOnly: true })).toBe(true);
    expect(industries(LIST)).toEqual(["Food", "Health", "Logistics"]);
  });

  it("writes the slots in words, not colour only", () => {
    expect(slotsText(3, 5)).toBe("3 of 5 slots open");
    expect(slotsText(1, 1)).toBe("1 of 1 slot open");
    expect(slotsText(2, 4, false)).toBe("2 of 4 open");
    expect(slotsText(0, 0)).toBe("No slots yet");
    expect(filledPercent(5, 2)).toBe(40);
    expect(filledPercent(2, 5)).toBe(100);
    expect(filledPercent(0, 0)).toBe(0);
    expect(summary(applyFilters(LIST, NO_FILTERS))).toBe("5 companies · 3 with open slots");
    expect(summary([LIST[0]])).toBe("1 company · 1 with open slots");
  });

  it("shows three department chips, then +N more", () => {
    expect(chips(["A", "B", "C", "D", "E"])).toEqual({ shown: ["A", "B", "C"], more: 2 });
    expect(chips(["A"])).toEqual({ shown: ["A"], more: 0 });
  });

  it("says when the offline copy was saved", () => {
    const now = Date.UTC(2026, 11, 7, 12, 0, 0);
    expect(lastUpdated(now - 20_000, now)).toBe("Last updated just now");
    expect(lastUpdated(now - 60_000, now)).toBe("Last updated 1 minute ago");
    expect(lastUpdated(now - 2 * 3_600_000, now)).toBe("Last updated 2 hours ago");
    expect(lastUpdated(now - 3 * 86_400_000, now)).toBe("Last updated 3 days ago");
  });
});

/** Amendment 2: may tugma (galing sa server); gawa-gawang datos */
function matched(
  id: number, name: string, open: number, level: DirectoryCompany["matchLevel"], skills: string[], have: string[],
): DirectoryCompany {
  const base = co(id, name, open, Math.max(open, 2), "Tech");
  return {
    ...base,
    skills,
    matchedSkills: have,
    matchLevel: level,
    recommended: open > 0 && (level === "GOOD" || level === "STRONG"),
  };
}

const MATCHES = [
  co(10, "Delta Works", 1, 2, "Tech"), // walang skills: walang tugma-info
  matched(11, "Echo Labs", 3, "NONE", ["Go", "Rust"], []),
  matched(12, "Cedar Clinic", 2, "SOME", ["Excel", "Nursing", "Filing", "First Aid"], ["Excel"]),
  matched(13, "Bayside Tech", 0, "GOOD", ["React", "SQL", "Java", "Python"], ["React", "SQL"]),
  matched(14, "Aurora Foods", 1, "STRONG", ["React", "SQL"], ["React", "SQL"]),
  matched(15, "Acacia Labs", 1, "STRONG", ["React"], ["React"]),
];

describe("Companies directory: skill matching", () => {
  it("sorts by Best match, then open slots, then name, with no penalty for companies without skills", () => {
    const best = { ...NO_FILTERS, sort: "best" as const };
    expect(applyFilters(MATCHES, best).map((c) => c.id)).toEqual([15, 14, 13, 12, 11, 10]);
    // Walang skills ang student: ang dating ayos (bakanteng slots, saka pangalan)
    expect(applyFilters(MATCHES, NO_FILTERS).map((c) => c.id)).toEqual([11, 12, 15, 14, 10, 13]);
  });

  it("uses Best match by default only for a student with skills", () => {
    expect(defaultSort(true)).toBe("best");
    expect(defaultSort(false)).toBe("open");
    expect(sortsFor(true).map((s) => s.value)).toEqual(["best", "open", "name", "slots"]);
    expect(sortsFor(false).map((s) => s.value)).toEqual(["open", "name", "slots"]);
  });

  it("filters Recommended only, never a full company", () => {
    const rec = { ...NO_FILTERS, recommendedOnly: true, sort: "best" as const };
    expect(applyFilters(MATCHES, rec).map((c) => c.id)).toEqual([15, 14]);
    expect(MATCHES.find((c) => c.id === 13)!.recommended).toBe(false);
    expect(applyFilters(MATCHES, { ...rec, industry: "Food" })).toEqual([]);
    expect(hasFilters({ ...NO_FILTERS, recommendedOnly: true })).toBe(true);
  });

  it("lists the skills the student does not have as Also helpful, only when there is a match", () => {
    expect(alsoHelpful(MATCHES[3])).toEqual(["Java", "Python"]);
    expect(alsoHelpful(MATCHES[4])).toEqual([]);
    expect(alsoHelpful(MATCHES[0])).toEqual([]);
    expect(alsoHelpful({ ...MATCHES[3], matchedSkills: undefined })).toEqual([]);
  });

  it("explains empty results and points to the skills in the profile", () => {
    expect(emptyText({ ...NO_FILTERS, recommendedOnly: true })).toBe(
      "No recommended companies right now. Turn off Recommended only to see all companies.");
    expect(emptyText({ ...NO_FILTERS, recommendedOnly: true, search: "x" })).toBe("No companies match your search.");
    expect(emptyText({ ...NO_FILTERS, search: "x" })).toBe("No companies match your search.");
    expect(SKILLS_HINT).toBe("Add your skills in your profile to see companies that match you.");
    expect(PROFILE_SKILLS).toBe("/profile#skills");
    expect(MATCH_NOTE).toBe("Matches are suggestions based on skills. Your coordinator decides placements.");
  });
});
