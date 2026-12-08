import { describe, expect, it } from "vitest";
import { AxiosError, AxiosHeaders } from "axios";
import {
  UNSUBMIT_OFF_TEXT,
  UNSUBMIT_TITLE,
  UNSUBMITTED_TOAST,
  checkedNote,
  historyTime,
  isStatusChanged,
  turnInDescription,
  turnedInNote,
  unsubmitButton,
  unsubmitDescription,
} from "@/lib/unsubmit";
import { ALL_FEATURES_ON } from "@/lib/studentFeatures";

/**
 * Batch 30: pagbawi (unsubmit) ng naipasa, kasama ang Checked na, at ang setting ng coordinator na
 * "Don't allow students to unsubmit". Gawa-gawang datos lang.
 */
const sources = import.meta.glob<string>(
  [
    "../pages/student/Work.tsx",
    "../pages/coordinator/Settings.tsx",
    "../pages/coordinator/RequirementSubmissions.tsx",
    "../components/NotificationBell.tsx",
  ],
  { query: "?raw", import: "default", eager: true },
);
const src = (name: string) => {
  const key = Object.keys(sources).find((k) => k.endsWith(name));
  if (!key) throw new Error(`missing ${name}`);
  return sources[key];
};

function conflict(data: unknown, status = 409) {
  const headers = new AxiosHeaders();
  return new AxiosError("x", "ERR_BAD_REQUEST", undefined, undefined, {
    status,
    statusText: "",
    headers,
    config: { headers },
    data,
  });
}

describe("Batch 30: the Unsubmit button", () => {
  it("is active when allowed, disabled with the reason when the coordinator turned it off, hidden otherwise", () => {
    expect(unsubmitButton({ canUnsubmit: true, unsubmitBlocked: null })).toEqual({ show: true, disabled: false, reason: null });
    expect(unsubmitButton({ canUnsubmit: false, unsubmitBlocked: UNSUBMIT_OFF_TEXT })).toEqual({
      show: true,
      disabled: true,
      reason: "Your coordinator turned this off. Ask them to return it to you.",
    });
    expect(unsubmitButton({ canUnsubmit: false })).toEqual({ show: false, disabled: true, reason: null });
  });

  it("the confirm dialog says it can be submitted again, and warns when it was already checked", () => {
    expect(UNSUBMIT_TITLE).toBe("Take this back?");
    expect(unsubmitDescription(false, false)).toContain("You can submit it again.");
    expect(unsubmitDescription(false, false)).not.toContain("checked");
    expect(unsubmitDescription(true, false)).toContain("It will need to be checked again.");
    expect(unsubmitDescription(true, false)).not.toContain("hours");
    expect(unsubmitDescription(true, true)).toContain("Its hours won't count until it's checked again.");
    expect(UNSUBMITTED_TOAST).toBe("Unsubmitted. You can edit your work again.");
  });

  it("the notes match what the student can do", () => {
    expect(checkedNote(true)).toContain("unsubmit it first");
    expect(checkedNote(false)).toBe("Your coordinator checked this. It's now locked and can't be changed.");
    expect(turnedInNote(true)).toContain("Unsubmit if you need to change something.");
    expect(turnedInNote(false)).not.toContain("Unsubmit");
    expect(turnInDescription(true)).toContain("You can unsubmit it later");
    expect(turnInDescription(false)).toContain("doesn't allow taking it back");
  });

  it("the student page uses them; the old 'until it's checked' text is gone", () => {
    const work = src("Work.tsx");
    expect(work).toContain("unsubmitButton(");
    expect(work).toContain('id="unsubmit-reason"');
    expect(work).toContain('aria-describedby={unsubmitUi.reason ? "unsubmit-reason" : undefined}');
    expect(work).toContain("title={UNSUBMIT_TITLE}");
    expect(work).toContain('aria-label="History"');
    expect(work).not.toContain("You can still unsubmit until it's checked.");
  });

  it("students of a coordinator without the setting can unsubmit (default)", () => {
    expect(ALL_FEATURES_ON.unsubmit).toBe(true);
  });
});

describe("Batch 30: history and collisions", () => {
  it("formats the history time and accepts a missing one", () => {
    expect(historyTime(null)).toBe("");
    expect(historyTime("not a date")).toBe("");
    expect(historyTime("2099-03-05T14:02:00")).toMatch(/^Mar 5, 2:02\s?PM$/);
  });

  it("recognises the 409 STATUS_CHANGED answer only", () => {
    expect(isStatusChanged(conflict({ code: "STATUS_CHANGED", message: "x" }))).toBe(true);
    expect(isStatusChanged(conflict({ code: "SEMESTER_ARCHIVED", message: "x" }))).toBe(false);
    expect(isStatusChanged(conflict("text", 409))).toBe(false);
    expect(isStatusChanged(conflict({ code: "STATUS_CHANGED" }, 400))).toBe(false);
    expect(isStatusChanged(new Error("x"))).toBe(false);
  });
});

describe("Batch 30: coordinator screens", () => {
  it("Settings has the switch, off by default on the server, with its own toast", () => {
    const settings = src("Settings.tsx");
    expect(settings).toContain('key: "unsubmitLocked"');
    expect(settings).toContain("Don't allow students to unsubmit");
    expect(settings).toContain("You can still return it to them for revision.");
    expect(settings).toContain("Students can no longer unsubmit their work.");
  });

  it("the review page sends the status it shows, reloads on a collision and shows the history", () => {
    const page = src("RequirementSubmissions.tsx");
    expect(page.match(/expected: student\.status/g)?.length).toBeGreaterThanOrEqual(5);
    expect(page).toContain("isStatusChanged(err)");
    expect(page).toContain("<SubmissionHistoryList");
  });

  it("the bell shows taken-back work, highlighted when it was checked", () => {
    const bell = src("NotificationBell.tsx");
    expect(bell).toContain('t === "unsubmitted_checked"');
    expect(bell).toContain('t === "unsubmitted"');
  });
});
