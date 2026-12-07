/// <reference types="node" />
// Batch 23: ang Privacy contact na itinatakda ng director. Gawa-gawang datos lang.
import { readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { DEFAULT_RETENTION, normalizePrivacyInfo, PRIVACY_FALLBACK } from "@/lib/privacy";
import { contactFromForm, contactSentence, telHref, validatePrivacyForm, type PrivacyForm } from "@/lib/privacyContact";
import { PRIVACY_CONTACT_TITLE, PrivacyContactSection } from "@/components/privacy/PrivacyContactSection";

const empty: PrivacyForm = { name: "", position: "", email: "", phone: "", retention: "" };

function render(contact: Parameters<typeof PrivacyContactSection>[0]["contact"]) {
  return renderToStaticMarkup(createElement(PrivacyContactSection, { contact }));
}

describe("the notice section", () => {
  it("with a full contact shows every line, email and phone as links", () => {
    const html = render({ name: "Ana Cruz", position: "Records Office", email: "privacy@example.test", phone: "+63 917 000 0000" });
    expect(html).toContain(PRIVACY_CONTACT_TITLE);
    expect(html).toContain("Ana Cruz");
    expect(html).toContain("Records Office");
    expect(html).toContain('href="mailto:privacy@example.test"');
    expect(html).toContain('href="tel:+639170000000"');
    expect(html).not.toContain("coordinator");
  });

  it("with an email only shows no empty line", () => {
    const html = render({ name: null, position: null, email: "privacy@example.test", phone: null });
    expect(html).toContain("privacy@example.test");
    expect(html).not.toMatch(/<p[^>]*>\s*<\/p>/);
    expect(html).not.toContain("tel:");
  });

  it("without a contact says to contact the coordinator, with no box", () => {
    const html = render(null);
    expect(html).toContain(PRIVACY_CONTACT_TITLE);
    expect(html).toContain("please contact your coordinator");
    expect(html).not.toContain("mailto:");
    expect(html).not.toContain("rounded-lg border");
  });

  it("never shows a placeholder or the old DPO wording", () => {
    for (const html of [render(null), render({ name: null, position: null, email: "a@example.test", phone: null })]) {
      expect(html).not.toMatch(/TO BE FILLED|Data Protection Officer|DPO/);
    }
  });
});

describe("the public answer", () => {
  it("the fallback is the coordinator and the default retention", () => {
    expect(PRIVACY_FALLBACK.contact).toBeNull();
    expect(PRIVACY_FALLBACK.retention).toBe(DEFAULT_RETENTION);
  });

  it("an empty or old-shaped answer never brings a placeholder", () => {
    const old = { dpoName: "[DPO NAME - TO BE FILLED]", dpoEmail: "[DPO EMAIL - TO BE FILLED]",
      retention: "[RETENTION PERIOD - TO BE FILLED]", version: "2026-11" };
    const n = normalizePrivacyInfo(old);
    expect(n.contact).toBeNull();
    expect(n.retention).toBe(DEFAULT_RETENTION);
    expect(normalizePrivacyInfo(null)).toEqual(PRIVACY_FALLBACK);
    expect(normalizePrivacyInfo({ contact: { email: "  " }, retention: "", version: "2026-12" }).contact).toBeNull();
  });

  it("keeps only the contact fields", () => {
    const n = normalizePrivacyInfo({ contact: { name: "Ana", email: "a@example.test", directorId: 7 }, retention: "five years",
      version: "2026-12", changedBy: "Someone" });
    expect(Object.keys(n).sort()).toEqual(["contact", "retention", "version"]);
    expect(Object.keys(n.contact ?? {}).sort()).toEqual(["email", "name", "phone", "position"]);
    expect(n.retention).toBe("five years");
  });
});

describe("the admin form rules (same as the server)", () => {
  it("everything empty is fine (no contact)", () => {
    expect(validatePrivacyForm(empty)).toEqual({});
    expect(validatePrivacyForm({ ...empty, name: "  ", email: " " })).toEqual({});
    expect(contactFromForm({ ...empty, name: "  " })).toBeNull();
  });

  it("email is required when anything else is set", () => {
    expect(validatePrivacyForm({ ...empty, phone: "0917 000 0000" }).email).toBeTruthy();
    expect(validatePrivacyForm({ ...empty, name: "Ana" }).email).toBeTruthy();
    expect(validatePrivacyForm({ ...empty, position: "Records Office" }).email).toBeTruthy();
    expect(validatePrivacyForm({ ...empty, retention: "five years" })).toEqual({});
  });

  it("formats and limits", () => {
    expect(validatePrivacyForm({ ...empty, email: "not-an-email" }).email).toBeTruthy();
    expect(validatePrivacyForm({ ...empty, email: "a@b" }).email).toBeTruthy();
    expect(validatePrivacyForm({ ...empty, email: "ok@example.test" })).toEqual({});
    expect(validatePrivacyForm({ ...empty, email: "ok@example.test", name: "n".repeat(121) }).name).toBeTruthy();
    expect(validatePrivacyForm({ ...empty, email: "ok@example.test", name: "n".repeat(120) }).name).toBeUndefined();
    expect(validatePrivacyForm({ ...empty, email: "ok@example.test", position: "p".repeat(121) }).position).toBeTruthy();
    expect(validatePrivacyForm({ ...empty, email: "ok@example.test", phone: "1".repeat(41) }).phone).toBeTruthy();
    expect(validatePrivacyForm({ ...empty, email: "ok@example.test", phone: "call me" }).phone).toBeTruthy();
    expect(validatePrivacyForm({ ...empty, retention: "r".repeat(301) }).retention).toBeTruthy();
    expect(validatePrivacyForm({ ...empty, email: "ok@example.test", name: "<b>Ana</b>" }).name).toBeTruthy();
    expect(validatePrivacyForm({ ...empty, retention: "five\nyears" }).retention).toBeTruthy();
  });

  it("the acknowledgement line", () => {
    expect(contactSentence(null)).toBe("Contact your coordinator.");
    expect(contactSentence({ name: "Ana Cruz", position: null, email: "a@example.test", phone: null }))
      .toBe("Contact Ana Cruz at a@example.test.");
    expect(contactSentence({ name: null, position: null, email: "a@example.test", phone: null })).toBe("Contact a@example.test.");
    expect(telHref("(075) 123-4567")).toBe("tel:0751234567");
  });
});

describe("no DPO placeholder anywhere in the app", () => {
  it("no 'TO BE FILLED', 'DPO' or 'Data Protection Officer' in src (tests excluded)", () => {
    const root = fileURLToPath(new URL("..", import.meta.url));
    const hits: string[] = [];
    const walk = (dir: string) => {
      for (const name of readdirSync(dir)) {
        const p = join(dir, name);
        if (statSync(p).isDirectory()) walk(p);
        else if (/\.(ts|tsx)$/.test(name) && !/\.test\.tsx?$/.test(name)) {
          const text = readFileSync(p, "utf8");
          if (/TO BE FILLED|Data Protection Officer|\bDPO\b|dpoName|dpoEmail/.test(text)) hits.push(p);
        }
      }
    };
    walk(root);
    expect(hits).toEqual([]);
  });

  it("the acknowledgement screen uses the contact, not the DPO", () => {
    const src = readFileSync(fileURLToPath(new URL("../components/privacy/PrivacyAcknowledge.tsx", import.meta.url)), "utf8");
    expect(src).toContain("info.contact");
    expect(src).toContain("Contact your coordinator.");
  });
});
