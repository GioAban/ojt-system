import { describe, expect, it } from "vitest";
import {
  NO_ANGLE,
  companyContactError,
  supervisorEmailError,
  supervisorMissing,
  supervisorPositionError,
  validateSupervisorRequired,
} from "@/lib/company";

/**
 * Batch 28: opsyonal ang contact number ng company at ang posisyon, contact number at email ng immediate supervisor.
 * Ang pangalan lang ang kailangan; ang ibinigay na halaga ay sinusuri pa rin.
 */
const forms = import.meta.glob<string>(
  ["../pages/CompanyRequestPublic.tsx", "../components/companies/LinkRequestReview.tsx",
    "../components/companies/CompanyFormDialog.tsx", "../components/companies/SupervisorFields.tsx"],
  { query: "?raw", import: "default", eager: true },
);
const src = (name: string) => {
  const key = Object.keys(forms).find((k) => k.endsWith(name));
  if (!key) throw new Error(`missing ${name}`);
  return forms[key];
};
/** Ang tag ng Field na may ganitong htmlFor (hanggang sa unang ">") */
const fieldTag = (source: string, htmlFor: string) => {
  const at = source.indexOf(`htmlFor=${htmlFor}`);
  if (at < 0) throw new Error(`no field ${htmlFor}`);
  const start = source.lastIndexOf("<Field", at);
  return source.slice(start, source.indexOf(">", at));
};

const EMPTY = { name: "", position: "", contact: "", email: "" };

describe("Batch 28: the immediate supervisor needs only a name", () => {
  it("a name alone is enough; blanks and spaces are fine", () => {
    expect(validateSupervisorRequired({ ...EMPTY, name: "Ana Cruz" })).toEqual({});
    expect(validateSupervisorRequired({ name: "Ana Cruz", position: "  ", contact: " ", email: "   " })).toEqual({});
  });

  it("the name is still required", () => {
    expect(validateSupervisorRequired(EMPTY).name).toBe("Enter the immediate supervisor's name.");
    expect(Object.keys(validateSupervisorRequired(EMPTY))).toEqual(["name"]);
  });

  it("given values are still checked", () => {
    const e = validateSupervisorRequired({ name: "Ana", position: "Head <b>", contact: "0917 > 1", email: "nope" });
    expect(e.position).toBe(NO_ANGLE);
    expect(e.contact).toBe(NO_ANGLE);
    expect(e.email).toBe("Enter a valid email address.");
    expect(supervisorPositionError("p".repeat(256))).not.toBeNull();
    expect(supervisorEmailError(`${"a".repeat(250)}@x.test`)).toBe("Enter a valid email address.");
    expect(supervisorEmailError(" ana@example.test ")).toBeNull();
  });

  it("the company contact number is optional but checked when given", () => {
    expect(companyContactError("")).toBeNull();
    expect(companyContactError("   ")).toBeNull();
    expect(companyContactError("0917 000 0000 / (075) 000 0000")).toBeNull();
    expect(companyContactError("<0917>")).toBe(NO_ANGLE);
    expect(companyContactError("9".repeat(256))).not.toBeNull();
  });

  it("the 'Supervisor info missing' badge is only for a missing name", () => {
    const base = { supervisorName: "Ana Cruz", supervisorPosition: null, supervisorContactNumber: null, supervisorEmail: null };
    expect(supervisorMissing(base)).toBe(false);
    expect(supervisorMissing({ ...base, supervisorName: " " })).toBe(true);
    expect(supervisorMissing({ ...base, supervisorName: "N/A" })).toBe(true);
  });
});

describe("Batch 28: the forms show (optional), not an asterisk", () => {
  it("public form: company contact, position, contact number and email are not required; the name is", () => {
    const s = src("CompanyRequestPublic.tsx");
    for (const id of ['"companyContact"', '"contactPosition"', '"contactNumber"', '"contactEmail"']) {
      expect(fieldTag(s, id)).not.toMatch(/\brequired\b/);
    }
    expect(fieldTag(s, '"contactName"')).toMatch(/\brequired\b/);
    expect(s).not.toContain("All fields are required");
  });

  it("coordinator review sheet: the same four are not required", () => {
    const s = src("LinkRequestReview.tsx");
    for (const id of ['"lr-phone"', '"lr-pos"', '"lr-supphone"', '"lr-supemail"']) {
      expect(fieldTag(s, id)).not.toMatch(/\brequired\b/);
    }
    expect(fieldTag(s, '"lr-sup"')).toMatch(/\brequired\b/);
  });

  it("coordinator Add / Edit company: the contact number and the supervisor's other fields are optional", () => {
    expect(fieldTag(src("CompanyFormDialog.tsx"), '"co-contact"')).not.toMatch(/\brequired\b/);
    const s = src("SupervisorFields.tsx");
    expect(fieldTag(s, "{`${idPrefix}-name`}")).toMatch(/required=\{required\}/);
    for (const id of ["{`${idPrefix}-pos`}", "{`${idPrefix}-contact`}", "{`${idPrefix}-email`}"]) {
      expect(fieldTag(s, id)).not.toMatch(/\brequired\b/);
    }
  });
});
