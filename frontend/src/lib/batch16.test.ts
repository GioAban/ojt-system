import { beforeEach, describe, expect, it } from "vitest";
import { clearSetupDraft, loadSetupDraft, saveSetupDraft, SETUP_DRAFT_MINUTES } from "@/lib/setupDraft";
import { passwordStrength } from "@/lib/passwordStrength";
import { checkContacts, contactsLineError, contactsOf, joinContacts } from "@/lib/contactNumbers";

// Batch 16: ang draft ng setup ay hindi kailanman may password, at nag-e-expire

class MemoryStorage {
  private m = new Map<string, string>();
  getItem(k: string) { return this.m.has(k) ? this.m.get(k)! : null; }
  setItem(k: string, v: string) { this.m.set(k, String(v)); }
  removeItem(k: string) { this.m.delete(k); }
  values() { return [...this.m.values()]; }
  keys() { return [...this.m.keys()]; }
}

let store: MemoryStorage;
beforeEach(() => {
  store = new MemoryStorage();
  (globalThis as unknown as { window: unknown }).window = { sessionStorage: store };
});

describe("setup draft", () => {
  it("never writes a password, even if one is passed in", () => {
    const sneaky = { email: "juan@example.test", contact: "0917", privacyAccepted: true, newPassword: "Secret-123", confirmPassword: "Secret-123" };
    saveSetupDraft("2099-0001", sneaky, 1000);
    const raw = store.values().join(" ");
    expect(raw).not.toContain("Secret-123");
    expect(raw).not.toMatch(/password/i);
    expect(loadSetupDraft("2099-0001", 2000)).toEqual({ email: "juan@example.test", contact: "0917", privacyAccepted: true });
  });

  it("does not put the Student ID in the key", () => {
    saveSetupDraft("2099-0001", { email: "a@b.test", contact: "", privacyAccepted: false }, 1000);
    expect(store.keys().join(" ")).not.toContain("2099-0001");
  });

  it("expires after the draft window and is cleared on finish", () => {
    saveSetupDraft("2099-0002", { email: "a@b.test", contact: "", privacyAccepted: false }, 0);
    expect(loadSetupDraft("2099-0002", SETUP_DRAFT_MINUTES * 60_000 + 1)).toBeNull();
    saveSetupDraft("2099-0002", { email: "a@b.test", contact: "", privacyAccepted: false }, 0);
    clearSetupDraft("2099-0002");
    expect(loadSetupDraft("2099-0002", 1)).toBeNull();
  });

  it("keeps each student's draft apart", () => {
    saveSetupDraft("2099-0003", { email: "three@b.test", contact: "", privacyAccepted: false }, 0);
    expect(loadSetupDraft("2099-0004", 1)).toBeNull();
  });
});

describe("password strength", () => {
  it("rates short or one-kind passwords as weak", () => {
    expect(passwordStrength("abc").level).toBe("weak");
    expect(passwordStrength("abcdefghij").level).toBe("weak");
    expect(passwordStrength("abcdef12").level).toBe("okay");
    expect(passwordStrength("Abcdef-12345").level).toBe("strong");
  });
});

describe("contact numbers (Batch 16)", () => {
  it("keeps the order, drops blanks and flags repeats", () => {
    const c = checkContacts([" 0917 123 4567 ", "", "0928 765 4321", "09171234567"]);
    expect(c.values).toEqual(["0917 123 4567", "0928 765 4321"]);
    expect(c.errors).toEqual({ 3: "This number is already in the list." });
    expect(c.tooMany).toBeNull();
  });

  it("allows up to 5 (3 at setup) and one number per box", () => {
    expect(checkContacts(["1", "2", "3", "4", "5", "6"]).tooMany).toBe("You can add up to 5 contact numbers.");
    expect(checkContacts(["1", "2", "3", "4"], 3).tooMany).toBe("You can add up to 3 contact numbers.");
    expect(checkContacts(["0917 / 0928"]).errors[0]).toBe("Put one number in each box.");
    expect(contactsLineError("0917 123 4567 / 0928 765 4321")).toBeNull();
    expect(contactsLineError("1/2/3/4/5/6")).toBe("You can add up to 5 contact numbers.");
  });

  it("shows the primary number first, joined with a slash", () => {
    expect(contactsOf({ contact: "0917", contacts: ["0917", "0928"] })).toEqual(["0917", "0928"]);
    expect(contactsOf({ contact: "0917" })).toEqual(["0917"]);
    expect(contactsOf({ contact: null })).toEqual([]);
    expect(joinContacts(["0917", " ", "0928"])).toBe("0917 / 0928");
    expect(joinContacts([])).toBeNull();
  });
});
