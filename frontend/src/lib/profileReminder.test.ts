/// <reference types="node" />
// Ang paalalang "Finish your profile": nakalista kung ano ang kulang, dilaw kapag may kailangan, payak kapag photo lang.
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it } from "vitest";
import { ProfileReminder } from "@/components/student/ProfileReminder";
import { PROFILE_LABELS } from "@/lib/profileLabels";
import { FAMILY_NOTE, ITEM_TARGET, PHOTO_HINT, reminderItems, reminderTone } from "@/lib/profileReminder";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");

const ALL = ["contact", "address", "birthday", "family", "skills"];

function html(missing: string[] | undefined, photoVersion: string | null | undefined, onProfile = false) {
  return renderToStaticMarkup(createElement(MemoryRouter, null, createElement(ProfileReminder, { missing, photoVersion, onProfile })));
}

/** Ang mga nakalistang item (teksto ng bawat <li>) */
function listed(markup: string) {
  return [...markup.matchAll(/<li[^>]*>.*?>([^<]+)<\/(?:a|button)><\/li>/g)].map((m) => m[1].replace(/&#x27;/g, "'"));
}

describe("profile reminder items", () => {
  it("lists only what is still empty, in the Profile order, with the Profile labels", () => {
    expect(reminderItems(ALL, "v1").map((i) => i.label)).toEqual([
      "Contact numbers", "Address", "Birthday", "Parent's name", "Guardian's name", "Skills (at least one)",
    ]);
    expect(reminderItems(["birthday", "skills"], "v1").map((i) => i.key)).toEqual(["birthday", "skills"]);
    expect(reminderItems(["address"], "v1").map((i) => i.label)).toEqual([PROFILE_LABELS.address]);
    // Hindi kilalang susi mula sa server: hindi ipinapakita
    expect(reminderItems(["something-new"], "v1")).toEqual([]);
  });

  it("parent or guardian: both are listed when the rule says neither is filled", () => {
    const items = reminderItems(["family"], "v1");
    expect(items.map((i) => i.label)).toEqual([PROFILE_LABELS.parent, PROFILE_LABELS.guardian]);
    expect(FAMILY_NOTE).toBe("Your coordinator needs at least one of them.");
  });

  it("the photo is optional and only listed when it is known to be missing", () => {
    expect(reminderItems([], null)).toEqual([{ key: "photo", label: "Profile photo (optional)", optional: true }]);
    expect(reminderItems([], undefined)).toEqual([]);
    expect(reminderItems([], "abc")).toEqual([]);
    expect(reminderItems(["skills"], null).map((i) => i.key)).toEqual(["skills", "photo"]);
  });

  it("tone: warning when something needed is missing, info for the photo only, nothing when complete", () => {
    expect(reminderTone(reminderItems(["contact"], null))).toBe("warning");
    expect(reminderTone(reminderItems(["contact"], "v"))).toBe("warning");
    expect(reminderTone(reminderItems([], null))).toBe("info");
    expect(reminderTone(reminderItems([], "v"))).toBeNull();
    expect(reminderTone(reminderItems(undefined, undefined))).toBeNull();
  });
});

describe("profile reminder banner", () => {
  it("warning: amber, with the icon, the title and only the missing items as links to Profile", () => {
    const m = html(["birthday", "family"], "v1");
    expect(m).toContain('data-tone="warning"');
    expect(m).toContain('role="status"');
    expect(m).toContain("border-amber-400");
    expect(m).toContain("lucide-triangle-alert");
    expect(m).toContain("Finish your profile");
    expect(listed(m)).toEqual(["Birthday", "Parent's name", "Guardian's name"]);
    expect(m).toContain('href="/profile#birthday"');
    expect(m).toContain('href="/profile#guardian"');
    expect(m).toContain(`Parent&#x27;s name and Guardian&#x27;s name are both empty. ${FAMILY_NOTE}`);
    expect(m).not.toContain("Contact numbers");
    expect(m).toContain("Later");
  });

  it("photo only: a calm info hint, not the warning", () => {
    const m = html([], null);
    expect(m).toContain('data-tone="info"');
    expect(m).toContain(PHOTO_HINT);
    expect(m).toContain('href="/profile#photo"');
    expect(m).not.toContain("amber");
    expect(m).not.toContain("Finish your profile");
  });

  it("disappears when everything is filled (and while the photo is not known yet)", () => {
    expect(html([], "v1")).toBe("");
    expect(html([], undefined)).toBe("");
    expect(html(undefined, undefined)).toBe("");
    // ang listahan mula sa server ay hindi pa dumarating: walang photo hint nang maaga
    expect(html(undefined, null)).toBe("");
  });

  it("on Profile: buttons that open the card's Edit, and no Later", () => {
    const m = html(["contact", "skills"], null, true);
    expect(listed(m)).toEqual(["Contact numbers", "Skills (at least one)", "Profile photo (optional)"]);
    expect(m).not.toContain("href=");
    expect(m).not.toContain("Later");
  });
});

describe("profile reminder wiring (source checks)", () => {
  it("the Profile page and its cards use the same labels", () => {
    const profile = read("pages/Profile.tsx");
    for (const k of ["birthday", "contacts", "parent", "guardian"]) {
      expect(profile).toContain(`{ key: "${k}", label: PROFILE_LABELS.${k},`);
    }
    expect(profile).toContain("title={PROFILE_LABELS.skills}");
    expect(read("components/profile/ProfileAddress.tsx")).toContain("{PROFILE_LABELS.address}");
    expect(read("components/profile/ProfilePhotoCard.tsx")).toContain("{PROFILE_LABELS.photo}");
    // ang paalala ay nasa Home at sa itaas ng Profile
    expect(read("pages/StudentHome.tsx")).toContain("<ProfileReminder missing={data?.profileMissing} photoVersion={photoVersion} />");
    expect(profile).toContain("<ProfileReminder missing={missing} photoVersion={photoVersion} onProfile />");
  }, 30_000);

  it("every item goes to a card and an Edit that exist on Profile", () => {
    const profile = read("pages/Profile.tsx");
    const section = read("components/profile/ProfileSection.tsx");
    const titles: Record<string, string> = {};
    for (const m of profile.matchAll(/<ProfileSection[^>]*?id="(\w+)" title="([^"]+)"/g)) titles[m[1]] = m[2];
    expect(titles).toEqual({ personal: "Personal details", contact: "Contact and address", family: "Parent or guardian" });
    expect(section).toContain("aria-label={`Edit ${title}`}");
    expect(section).toContain("const fid = `pf-${id}-${f.key}`");
    expect(profile).toContain('<div id="skills"');
    expect(read("components/profile/ProfilePhotoCard.tsx")).toContain('<Card id="photo"');
    expect(read("components/profile/ProfileAddress.tsx")).toContain('aria-label="Edit address"');
    expect(ITEM_TARGET.address).toEqual({ section: "contact", edit: "Edit address" });
    for (const t of Object.values(ITEM_TARGET)) {
      if (t.section in titles && t.edit && t.edit !== "Edit address") expect(t.edit).toBe(`Edit ${titles[t.section]}`);
      if (t.field) expect(t.field.startsWith(`pf-${t.section}-`)).toBe(true);
    }
  }, 30_000);

  it("no new rule: the list comes from the server's profileMissing on both pages", () => {
    const profile = read("pages/Profile.tsx");
    expect(profile).toContain('.get<StudentHomeData>("/student/requirements")');
    expect(read("pages/StudentHome.tsx")).toContain('.get<StudentHomeData>("/student/requirements")');
    expect(profile).toContain("setMissing(res.data.profileMissing)");
    expect(read("lib/profileReminder.ts")).not.toMatch(/profile\.|details\?\.|getParent|getGuardian|ContactNumbers/);
  }, 30_000);
});
