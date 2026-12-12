/// <reference types="node" />
// Batch 21: "Who needs this?" (Female only / Male only). Gawa-gawang datos lang.
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import {
  appliesToText,
  audienceBadge,
  audienceHint,
  audienceOf,
  audienceToSend,
  audienceNotSaved,
  AUDIENCE_NOT_SAVED,
  changeConfirmText,
  hasLiveStatus,
  noGenderText,
} from "@/lib/audience";
import { requirementResult } from "@/lib/listTemplates";
import { AudienceField } from "@/components/requirements/AudienceField";
import { AudienceBadge } from "@/components/requirements/AudienceBadge";
import { NotRequiredCell } from "@/components/tracking/NotRequiredCell";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (p: string) => readFileSync(SRC + p, "utf8");

describe("Who needs this? is optional and defaults to Everyone", () => {
  it("treats a missing or unknown value as Everyone", () => {
    expect(audienceOf(undefined)).toBe("ALL");
    expect(audienceOf(null)).toBe("ALL");
    expect(audienceOf("both")).toBe("ALL");
    expect(audienceOf("FEMALE")).toBe("FEMALE");
  });

  it("sends nothing for an untouched new requirement, and only a real change on edit", () => {
    expect(audienceToSend(false, "ALL", "ALL")).toBeUndefined();
    expect(audienceToSend(false, "ALL", "MALE")).toBe("MALE");
    expect(audienceToSend(true, "FEMALE", "FEMALE")).toBeUndefined();
    expect(audienceToSend(true, "FEMALE", "ALL")).toBe("ALL");
  });

  it("renders three choices with Everyone selected and a hint", () => {
    const html = renderToStaticMarkup(
      createElement(AudienceField, { value: "ALL", onChange: () => {}, hint: audienceHint("ALL") }),
    );
    expect(html).toContain("Who needs this?");
    expect(html.match(/role="radio"/g)?.length).toBe(3);
    expect(html).toMatch(/aria-checked="true"[^>]*>Everyone</);
    expect(html).toContain("Female students only");
    expect(html).toContain("Male students only");
    expect(html).toContain("Every student sees it and is counted.");
  });

  it("shows no badge for Everyone and a labelled badge otherwise", () => {
    expect(audienceBadge("ALL")).toBeNull();
    expect(renderToStaticMarkup(createElement(AudienceBadge, { value: "ALL" }))).toBe("");
    expect(renderToStaticMarkup(createElement(AudienceBadge, { value: "FEMALE" }))).toContain("Female only");
    expect(renderToStaticMarkup(createElement(AudienceBadge, { value: "MALE" }))).toContain("Male only");
  });

  it("words the hints and counts", () => {
    expect(audienceHint("FEMALE", 18, 40)).toBe("Only female students will see it and be counted. 18 of 40 students.");
    expect(appliesToText(18, 40)).toBe("Applies to 18 of 40 students");
    expect(noGenderText(1)).toBe("1 student has no sex at birth set, so it doesn't get this requirement.");
  });

  it("asks only when students are affected", () => {
    const base = { appliesTo: "FEMALE" as const, applicable: 4, total: 7, noGender: 0, gaining: 0 };
    expect(changeConfirmText({ ...base, losing: 0, filesKept: 0 })).toBeNull();
    const text = changeConfirmText({ ...base, losing: 3, filesKept: 2 });
    expect(text).toContain("3 students will no longer need this requirement.");
    expect(text).toContain("Nothing is deleted");
    expect(text).toContain('"Not required for this student"');
    expect(changeConfirmText({ ...base, appliesTo: "ALL", losing: 0, filesKept: 0, gaining: 3 })).toBe(
      "3 students will now need this requirement.",
    );
  });

  it("the form uses the field and confirms only on a later change", () => {
    const form = read("components/requirements/RequirementFormDialog.tsx");
    expect(form).toContain("<AudienceField");
    expect(form).toContain("audienceToSend(isEdit, savedAudience, audience)");
    expect(form).toContain("item && audience !== savedAudience && !confirmed");
  });
});

describe("N/A on the coordinator side", () => {
  it("is not matched by status filters or counts", () => {
    const statuses = { "1": "FOR_CHECKING", "2": "ASSIGNED" };
    expect(hasLiveStatus(statuses, undefined, "FOR_CHECKING")).toBe(true);
    expect(hasLiveStatus(statuses, [1], "FOR_CHECKING")).toBe(false);
    expect(hasLiveStatus(statuses, [1], "ASSIGNED")).toBe(true);
    expect(hasLiveStatus(statuses, [1, 2], "ASSIGNED")).toBe(false);
  });

  it("renders N/A with an icon and text; kept work can be opened", () => {
    const plain = renderToStaticMarkup(createElement(NotRequiredCell, { title: "Medical", hasWork: false, onView: () => {} }));
    expect(plain).toContain("N/A");
    expect(plain).toContain("<svg");
    expect(plain).toContain("Not required for this student");
    expect(plain).not.toContain("<button");
    const kept = renderToStaticMarkup(createElement(NotRequiredCell, { title: "Medical", hasWork: true, onView: () => {} }));
    expect(kept).toContain("<button");
    expect(kept).toContain("Work turned in earlier is kept");
  });

  it("reports say N/A, not Missing", () => {
    expect(requirementResult("ASSIGNED", "initial", "Approved")).toBe("Missing");
    expect(requirementResult("ASSIGNED", "initial", "Approved", true)).toBe("N/A");
    expect(requirementResult("CHECKED", "pre", "Deployed", true)).toBe("N/A");
    const fields = read("lib/reportFields.ts");
    expect(fields).toContain('if (e.notRequired?.includes(requirementId)) return { locked: "Not required for this student (N/A)." };');
  });

  it("tracking and the submissions page use N/A and keep it out of the numbers", () => {
    const tracking = read("pages/coordinator/Tracking.tsx");
    expect(tracking).toContain("<NotRequiredCell");
    expect(tracking).toContain("hasLiveStatus(s.statuses, s.notRequired, status)");
    const cards = read("components/tracking/TrackingCards.tsx");
    expect(cards).toContain("s.notRequired?.includes(r.id)");
    const subs = read("pages/coordinator/RequirementSubmissions.tsx");
    // Ang mga bilang ay sumusunod sa filter ng Subject code at Sex at birth (classStudents), N/A pa rin ay wala
    expect(subs).toContain("const students = classStudents.filter(isRequired);");
    expect(subs).toContain('if (!isRequired(s)) return false;');
  });
});

// Bug report: ang lalaki ay nakakita ng "Female only". Sanhi: ang server (8080) ay mas luma kaysa sa app, kaya
// tahimik nitong binalewala ang appliesTo at sinave bilang Everyone. Ngayon ay sinusuri ng form ang sagot.
describe("Batch 21: the form checks that the server saved Who needs this?", () => {
  it("flags a server that did not echo the choice back", () => {
    expect(audienceNotSaved("FEMALE", undefined)).toBe(true); // lumang server: walang appliesTo sa sagot
    expect(audienceNotSaved("FEMALE", "ALL")).toBe(true);
    expect(audienceNotSaved("MALE", "FEMALE")).toBe(true);
    expect(audienceNotSaved("FEMALE", "FEMALE")).toBe(false);
    expect(audienceNotSaved("FEMALE", "female")).toBe(false);
    // Walang ipinadala (Everyone, o edit na hindi binago): walang sinusuri
    expect(audienceNotSaved(undefined, undefined)).toBe(false);
    expect(audienceNotSaved(undefined, "ALL")).toBe(false);
  });

  it("checks both create and edit, and shows the reason instead of a generic error", () => {
    const form = read("components/requirements/RequirementFormDialog.tsx");
    expect(form.match(/audienceNotSaved\(send, res\.data\??\.appliesTo\)\) throw new Error\(AUDIENCE_NOT_SAVED\)/g)).toHaveLength(2);
    expect(form).toContain("setError(AUDIENCE_NOT_SAVED);");
    expect(AUDIENCE_NOT_SAVED).toContain("every student sees this requirement");
  });
});
