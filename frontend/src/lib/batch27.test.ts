/// <reference types="node" />
// Batch 27: ang sariling Profile at Change password ng coordinator at ng director.
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import { roleLabel } from "@/lib/accountLabels";
import { passwordStrength } from "@/lib/passwordStrength";
import {
  MSG, collapse, directorContactsError, nameError, passwordErrors, positionError, profileKind,
} from "@/lib/staffProfile";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");
const JAVA = fileURLToPath(new URL("../../../backend/src/main/java/com/iodev/practicum/", import.meta.url));
const java = (f: string) => readFileSync(join(JAVA, f), "utf8");

describe("the rules match the server", () => {
  it("uses the same messages as ProfileRules and StaffPasswordService", () => {
    const rules = java("service/ProfileRules.java");
    for (const m of ["Enter your full name.", "Use letters, spaces and . , ' - only.", "Don't use < or >."]) {
      expect(rules).toContain(`"${m}"`);
    }
    expect(rules).toContain("NAME_MIN = 2;");
    expect(rules).toContain("NAME_MAX = 100;");
    expect(rules).toContain("POSITION_MAX = 100;");
    expect(rules).toContain("DIRECTOR_CONTACT_MAX = 255;");
    const pw = java("service/StaffPasswordService.java");
    expect(pw).toContain(`"${MSG.sameAsCurrent}"`);
    expect(pw).toContain(`"${MSG.employeeNumber}"`);
    expect(pw).toContain('"Your current password is incorrect."');
    const pr = java("util/PasswordRules.java");
    expect(pr).toContain("MIN = 8;");
    expect(pr).toContain('"Password is too long (max 72 characters)."');
    expect(pr).toContain('"Passwords don\'t match."');
  });

  it("checks the name like the server", () => {
    expect(collapse("  María   dela  Cruz ")).toBe("María dela Cruz");
    expect(collapse("Ana\u00A0Cruz")).toBe("Ana Cruz");
    expect(nameError("   ")).toBe(MSG.nameRequired);
    expect(nameError("A")).toBe(MSG.nameShort);
    expect(nameError("A".repeat(101))).toBe(MSG.nameLong);
    expect(nameError("A".repeat(100))).toBeNull();
    expect(nameError("<b>Ana</b>")).toBe(MSG.nameChars);
    expect(nameError("Ana 2")).toBe(MSG.nameChars);
    expect(nameError("...")).toBe(MSG.nameChars);
    expect(nameError("María dela Cruz-Santos, Jr.")).toBeNull();
    expect(nameError("D'Angelo O’Brien")).toBeNull();
  });

  it("checks the position and the director's contact column", () => {
    expect(positionError("")).toBeNull();
    expect(positionError("OJT Coordinator, CITE Office")).toBeNull();
    expect(positionError("<script>")).toBe(MSG.noAngle);
    expect(positionError("P".repeat(101))).toBe(MSG.positionLong);
    expect(directorContactsError(["0917 000 0001", "0918 000 0002"])).toBeNull();
    expect(directorContactsError(["1".repeat(200), "2".repeat(200)])).toBe(MSG.directorContactsLong);
  });

  it("checks the password form before sending", () => {
    const ok = { currentPassword: "Old-pass-1", newPassword: "New-pass-12", confirmPassword: "New-pass-12" };
    expect(passwordErrors(ok)).toEqual({});
    expect(passwordErrors({ ...ok, currentPassword: "" }).currentPassword).toBe(MSG.currentRequired);
    expect(passwordErrors({ ...ok, newPassword: "short", confirmPassword: "short" }).newPassword).toBe(MSG.passwordShort);
    expect(passwordErrors({ ...ok, newPassword: "é".repeat(40), confirmPassword: "é".repeat(40) }).newPassword).toBe(MSG.passwordLong);
    expect(passwordErrors({ ...ok, confirmPassword: "nope" }).confirmPassword).toBe(MSG.mismatch);
    expect(passwordErrors({ ...ok, newPassword: "Old-pass-1", confirmPassword: "Old-pass-1" }).newPassword).toBe(MSG.sameAsCurrent);
    expect(passwordErrors({ ...ok, newPassword: "emp-0001", confirmPassword: "emp-0001" }, "EMP-0001").newPassword).toBe(MSG.employeeNumber);
    expect(passwordErrors({ ...ok, newPassword: "emp-0001", confirmPassword: "emp-0001" }, null)).toEqual({});
  });

  it("keeps the same strength hint as Account setup", () => {
    expect(passwordStrength("abc").label).toBe("Weak");
    expect(passwordStrength("abcdefg1").label).toBe("Okay");
    expect(passwordStrength("Abcdefgh12!x").label).toBe("Strong");
  });
});

describe("the Profile page by role", () => {
  it("routes each role to its own page", () => {
    expect(profileKind("STUDENT")).toBe("student");
    expect(profileKind("COORDINATOR")).toBe("coordinator");
    expect(profileKind("STAFF")).toBe("coordinator");
    expect(profileKind("ADMIN")).toBe("director");
    expect(profileKind(null)).toBe("none");
    const page = read("pages/Profile.tsx");
    expect(page).toContain('case "coordinator": return <CoordinatorProfilePage />;');
    expect(page).toContain('case "director": return <DirectorProfilePage />;');
  });

  it("shows the role as Director, never Admin", () => {
    expect(roleLabel("ADMIN")).toBe("Director");
    const director = read("pages/admin/Profile.tsx");
    expect(director).toContain('role="Director"');
    expect(director).toContain('value: "Director"');
    // Walang nakikitang "Admin" (sa mga string at JSX na teksto)
    expect(director.replace(/\/\*[\s\S]*?\*\/|\/\/.*$/gm, "")).not.toMatch(/["'>][^"'<]*\bAdmin\b/);
  });

  it("explains every read-only value", () => {
    const c = read("pages/coordinator/Profile.tsx");
    expect(c).toContain("Ask the director to change it.");
    expect(c).toContain("The director manages these. Ask them if something needs to change.");
    for (const label of ["Email", "Employee number", "Professional titles", "Program", "College", "Role"]) {
      expect(c).toContain(`label: "${label}"`);
    }
    const d = read("pages/admin/Profile.tsx");
    expect(d).toContain("ask the person who manages the system's database");
    expect(d).toContain("Forgot password on the sign-in page doesn't work for the Director account yet.");
    expect(d).not.toContain("position");
  });

  it("only links to Settings and Reports (nothing duplicated)", () => {
    const c = read("pages/coordinator/Profile.tsx");
    expect(c).toContain('to: "/settings"');
    expect(c).toContain('to: "/coordinator/reports"');
    expect(c).not.toMatch(/Signator(y|ies)Editor|PrivacyNoticeCard/);
    expect(read("pages/admin/Profile.tsx")).toContain('to: "/settings"');
  });
});

describe("the password card", () => {
  const card = read("components/profile/ChangePasswordCard.tsx");

  it("has show/hide toggles, the strength hint and the right autocomplete", () => {
    expect(card).toContain('aria-label={show ? "Hide password" : "Show password"}');
    expect(card.match(/<PasswordInput /g)?.length).toBe(3);
    expect(card).toContain('autoComplete="current-password"');
    expect(card.match(/autoComplete="new-password"/g)?.length).toBe(2);
    expect(card).toContain("Strength: {strength.label}");
  });

  it("keeps this device signed in with the new token and never stores a password", () => {
    expect(card).toContain('localStorage.setItem("token", res.data.token)');
    expect(card).not.toMatch(/useFormDraft|createDraftStore|sessionStorage/);
    expect(card).not.toMatch(/console\.(log|info|warn|error)/);
    expect(card).toContain("Password changed. Other devices will need to sign in again.");
  });
});

describe("the details section", () => {
  const s = read("components/profile/StaffDetailsSection.tsx");

  it("works like the student Profile sections", () => {
    expect(s).toContain("Save changes");
    expect(s).toContain("Cancel");
    expect(s).toContain('notify.success("Your details saved.")');
    expect(s).toContain("We kept what you typed earlier on this device.");
    expect(s).toContain('e.key === "Escape"');
    expect(s).toContain("FEATURE_DBS.profile");
  });

  it("updates the name at the top after saving", () => {
    for (const f of ["pages/coordinator/Profile.tsx", "pages/admin/Profile.tsx"]) {
      expect(read(f)).toContain('localStorage.setItem("fullname", name)');
    }
  });
});
