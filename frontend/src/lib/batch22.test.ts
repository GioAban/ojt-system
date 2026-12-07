/// <reference types="node" />
// Batch 22: pag-verify ng account pagkatapos ng unang setup. Gawa-gawang datos lang.
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import {
  isWaitingResponse,
  linkStateText,
  loginOutcome,
  maskEmail,
  matchesWaiting,
  resendSecondsLeft,
  someNames,
  switchDialogText,
  switchDoneText,
  verifyConfirmText,
  VERIFICATION_LABEL,
} from "@/lib/verification";
import { ACCOUNT_STATE_HELP, ACCOUNT_STATE_LABEL, notSetUp, waitingVerification } from "@/lib/accountState";
import { cellText, sortValue } from "@/lib/studentsList";
import { STUDENT_COLUMNS, STUDENT_DEFAULT_HIDDEN } from "@/components/students/listColumns";
import { AccountStateBadge } from "@/components/students/AccountStateBadge";
import type { StudentRow } from "@/types/students";

const row = (over: Partial<StudentRow>): StudentRow => ({
  id: 1, studentNumber: "2099-00001", lastname: "DELA CRUZ", firstname: "JUAN", middleInitial: null, gender: "Male",
  year: "4th Year", contact: null, email: "juan@example.test", birthday: null, address: null, subjectCode: "BSIT",
  status: "For Approval", archived: false, companyName: null, departmentName: null, registered: false,
  ...over,
} as StudentRow);

describe("Batch 22: account states", () => {
  it("has a label, help text and badge for both waiting states", () => {
    expect(ACCOUNT_STATE_LABEL.VERIFY_EMAIL).toBe("Waiting for email verification");
    expect(ACCOUNT_STATE_LABEL.AWAITING_APPROVAL).toBe("Waiting for your verification");
    expect(ACCOUNT_STATE_HELP.VERIFY_EMAIL.length).toBeGreaterThan(10);
    for (const s of ["VERIFY_EMAIL", "AWAITING_APPROVAL"] as const) {
      const html = renderToStaticMarkup(createElement(AccountStateBadge, { state: s }));
      expect(html).toContain(ACCOUNT_STATE_LABEL[s]);
      expect(html).toContain("<svg"); // icon + text
    }
  });

  it("keeps waiting students out of Not set up yet", () => {
    expect(waitingVerification("VERIFY_EMAIL")).toBe(true);
    expect(waitingVerification("AWAITING_APPROVAL")).toBe(true);
    expect(waitingVerification("IMPORTED")).toBe(false);
    expect(notSetUp("VERIFY_EMAIL")).toBe(false);
    expect(notSetUp("AWAITING_APPROVAL")).toBe(false);
    expect(notSetUp("IMPORTED")).toBe(true);
  });

  it("filters waiting, waiting for email and waiting for you", () => {
    expect(matchesWaiting("waiting", "VERIFY_EMAIL")).toBe(true);
    expect(matchesWaiting("waiting", "AWAITING_APPROVAL")).toBe(true);
    expect(matchesWaiting("waiting", "REGISTERED")).toBe(false);
    expect(matchesWaiting("waitingemail", "AWAITING_APPROVAL")).toBe(false);
    expect(matchesWaiting("waitingyou", "AWAITING_APPROVAL")).toBe(true);
    expect(matchesWaiting("waitingyou", "IMPORTED")).toBe(false);
  });
});

describe("Batch 22: sign-in responses", () => {
  it("routes the login and setup answer to session, setup or waiting", () => {
    expect(loginOutcome({ token: "t", email: "a@b.c", role: "STUDENT" })).toBe("session");
    expect(loginOutcome({ setup: true, setupToken: "s", firstName: "J" })).toBe("setup");
    const w = { waiting: true, waitingToken: "w", mode: "EMAIL", email: "j***@example.test", firstName: "J" };
    expect(loginOutcome(w)).toBe("waiting");
    expect(isWaitingResponse(w)).toBe(true);
    expect(isWaitingResponse({ waiting: true, waitingToken: "" })).toBe(false);
    expect(loginOutcome("Invalid")).toBe("unknown");
    expect(loginOutcome(null)).toBe("unknown");
  });

  it("masks the email like the server", () => {
    expect(maskEmail("juan@example.test")).toBe("j***@example.test");
    expect(maskEmail("x")).toBe("***");
    expect(maskEmail(null)).toBe("");
  });

  it("counts down to the next resend", () => {
    const now = Date.parse("2026-12-07T10:00:00");
    expect(resendSecondsLeft("2026-12-07T10:00:45", now)).toBe(45);
    expect(resendSecondsLeft("2026-12-07T09:59:00", now)).toBe(0);
    expect(resendSecondsLeft(null, now)).toBe(0);
    expect(resendSecondsLeft("not a date", now)).toBe(0);
  });

  it("explains every link result", () => {
    for (const s of ["VERIFIED", "ALREADY_VERIFIED", "EXPIRED", "USED", "CLOSED", "INVALID", "REPORTED"] as const) {
      const t = linkStateText(s);
      expect(t.title.length).toBeGreaterThan(5);
      expect(t.text.length).toBeGreaterThan(10);
    }
    expect(linkStateText("VERIFIED").title).toBe("Your account is ready");
    expect(linkStateText("VERIFIED").signIn).toBe(true);
    expect(linkStateText("REPORTED").signIn).toBe(false);
    expect(linkStateText("EXPIRED").text).toContain("Send a new link");
  });
});

describe("Batch 22: coordinator texts", () => {
  it("shows the count, a few names and the skipped ones before Verify", () => {
    const one = verifyConfirmText(["DELA CRUZ, JUAN"], 0);
    expect(one.title).toBe("Verify DELA CRUZ, JUAN?");
    expect(one.body).toContain("unconfirmed");
    expect(one.skipped).toBe("");
    const many = verifyConfirmText(["A, A", "B, B", "C, C", "D, D", "E, E"], 2);
    expect(many.title).toBe("Verify 5 students?");
    expect(many.names).toBe("A, A; B, B; C, C and 2 more");
    expect(many.skipped).toBe("2 selected students aren't waiting and will be skipped.");
    expect(many.action).toBe("Verify 5");
    expect(someNames(["A", "B"])).toBe("A; B");
  });

  it("explains the switch with counts and never promises approval", () => {
    const toManual = switchDialogText("MANUAL", 3);
    expect(toManual.body).toContain("3 students waiting for their email will wait for you instead");
    expect(toManual.body).toContain("Nobody is verified automatically");
    const toEmail = switchDialogText("EMAIL", 2);
    expect(toEmail.sendLinksLabel).toContain("these 2 students");
    expect(switchDialogText("EMAIL", 0).sendLinksLabel).toBe("");
    expect(switchDoneText({ mode: "EMAIL", moved: 2, linksSent: 1, linksNotSent: 1 })).toBe(
      "Students now verify by email. Sent 1 link; 1 couldn't be sent.");
    expect(switchDoneText({ mode: "MANUAL", moved: 3, linksSent: 0, linksNotSent: 0 })).toBe(
      "You now verify students yourself. 3 are waiting for you.");
  });
});

describe("Batch 22: Students list columns", () => {
  it("adds four hidden Account columns with the same keys as the server export", () => {
    const keys = ["verificationStatus", "verifiedAt", "verifiedBy", "verifyLinkSentAt"] as const;
    for (const k of keys) {
      const col = STUDENT_COLUMNS.find((c) => c.key === k);
      expect(col?.group, k).toBe("Account");
      expect(STUDENT_DEFAULT_HIDDEN).toContain(k);
    }
    const here = fileURLToPath(new URL(".", import.meta.url));
    const server = readFileSync(`${here}../../../backend/src/main/java/com/iodev/practicum/service/StudentListExportService.java`, "utf8");
    for (const k of keys) expect(server, k).toContain(`COLUMNS.put("${k}"`);
    for (const [k, v] of Object.entries(VERIFICATION_LABEL)) expect(server).toContain(`case "${k}" -> "${v}"`);
  });

  it("shows the verification of a row", () => {
    const s = row({
      accountState: "VERIFY_EMAIL",
      verification: { status: "WAITING_EMAIL", verifiedAt: null, verifiedBy: null, linkSentAt: "2026-12-06T09:12:00", linkProblem: "NOT_SENT" },
    });
    expect(cellText(s, "verificationStatus")).toBe("Waiting: email");
    expect(cellText(s, "verifyLinkSentAt")).toContain("couldn't be sent");
    expect(sortValue(s, "verifyLinkSentAt")).toBe("2026-12-06T09:12");
    const v = row({
      accountState: "REGISTERED",
      verification: { status: "VERIFIED", verifiedAt: "2026-12-06T10:00:00", verifiedBy: "You", linkSentAt: null, linkProblem: null },
    });
    expect(cellText(v, "verifiedBy")).toBe("You");
    expect(cellText(v, "verificationStatus")).toBe("Verified");
    expect(cellText(row({}), "verificationStatus")).toBe("");
  });
});
