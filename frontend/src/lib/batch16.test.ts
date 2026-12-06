import { beforeEach, describe, expect, it } from "vitest";
import { clearSetupDraft, loadSetupDraft, saveSetupDraft, SETUP_DRAFT_MINUTES } from "@/lib/setupDraft";
import { passwordStrength } from "@/lib/passwordStrength";
import { courseLine } from "@/lib/courseLine";
import { checkContacts, contactsLineError, contactsOf, joinContacts } from "@/lib/contactNumbers";
import { courseCodeError, subjectCodeError } from "@/lib/students";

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

import { safeCell, toCsv } from "@/lib/safeCsv";
import { chunks, missingRequired, resultCsv, rowsFromRead, type ReadResult } from "@/lib/studentImport";
import { defaultPassword } from "@/lib/students";

describe("safe CSV", () => {
  it("guards formula-like cells but keeps phone numbers", () => {
    expect(safeCell("=SUM(A1)")).toBe("'=SUM(A1)");
    expect(safeCell("@cmd")).toBe("'@cmd");
    expect(safeCell("-2+3")).toBe("'-2+3");
    expect(safeCell("+63 917 123 4567")).toBe("+63 917 123 4567");
    expect(safeCell('DELA CRUZ, "JC"')).toBe('"DELA CRUZ, ""JC"""');
    expect(toCsv(["a"], [["Ñ"]]).startsWith("﻿a\r\nÑ")).toBe(true);
  });
});

describe("import helpers", () => {
  const read: ReadResult = {
    fileName: "x.csv", sheetName: null, headers: ["#", "Student ID", "Last Name", "First Name", "Sex at Birth", "Course"],
    rows: [{ line: 2, cells: ["1", "2099-1", "CRUZ", "ANA", "F", "BSIT"] }],
    mapping: { studentNumber: 1, lastname: 2, firstname: 3, gender: 4, course: 5 }, unmatched: [], needsMapping: false,
    ansi: false, fileWarning: null,
  };

  it("maps cells to fields and leaves unmapped ones blank", () => {
    const [row] = rowsFromRead(read, read.mapping);
    expect(row).toMatchObject({ line: 2, studentNumber: "2099-1", lastname: "CRUZ", gender: "F", subjectCode: "", email: "" });
    // Batch 16: opsyonal ang Course code; walang Block
    expect(missingRequired({ studentNumber: 0 })).toEqual(["Last name", "First name", "Gender"]);
    expect(row).not.toHaveProperty("block");
  });

  it("splits commits into chunks of 50", () => {
    expect(chunks(Array.from({ length: 120 }, (_, i) => i)).map((c) => c.length)).toEqual([50, 50, 20]);
  });

  it("result CSV never has a password column", () => {
    const rows = rowsFromRead(read, read.mapping);
    const csv = resultCsv(rows, [{ line: 2, studentNumber: "2099-1", name: "CRUZ, ANA", result: "CREATED", studentId: 1,
      reason: null, course: "BSIT", subjectCode: "C288" }]);
    expect(csv).not.toMatch(/password/i);
    expect(csv).toContain("Row,Student ID,Last name,First name,Course code,Subject code,Result,Reason");
    expect(csv).toContain("2,2099-1,CRUZ,ANA,BSIT,C288,Created,");
  });

  it("explains the same rule as the server", () => {
    expect(defaultPassword("2021-00123", "Dela Cruz", "Juan Carlos")).toBe("2021-00123JD");
    expect(defaultPassword("2022-0456", "Ñuñez", "María Ñiña")).toBe("2022-0456MN");
  });
});

describe("course line in the review header (Batch 16)", () => {
  it("shows the Course code and the Subject code when there is one", () => {
    expect(courseLine({ subjectCode: "BSIT", ojtSubjectCode: "C223-C224" })).toBe("BSIT · C223-C224");
    expect(courseLine({ subjectCode: "BSIT", ojtSubjectCode: "  " })).toBe("BSIT");
    expect(courseLine({ subjectCode: "BSIT" })).toBe("BSIT");
    expect(courseLine({ subjectCode: "", ojtSubjectCode: "C288" })).toBe("C288");
  });
});

describe("course code and subject code (Batch 16)", () => {
  it("uses the same characters as the server", () => {
    expect(courseCodeError("BSIT")).toBeNull();
    expect(courseCodeError("bs-it/2")).toBeNull();
    expect(courseCodeError("")).toBeNull();
    expect(courseCodeError("BS*IT")).toBe("Course code can only have letters, numbers, -, / and spaces.");
    expect(courseCodeError("X".repeat(51))).toMatch(/too long/);
    expect(subjectCodeError("C223-C224")).toBeNull();
    expect(subjectCodeError("C223, C224 & C225")).toBeNull();
    expect(subjectCodeError("C223#")).toBe("Subject code can only have letters, numbers, -, /, commas, & and spaces.");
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
