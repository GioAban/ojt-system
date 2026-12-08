/// <reference types="node" />
// Batch 24 (commit 3): Reset data ng isang semester, at ang pag-sign out kapag wala na ang account. Gawa-gawang datos lang.
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { AxiosError, AxiosHeaders, type AxiosResponse } from "axios";
import { beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("@/offline/logout", () => ({ logoutAndClear: vi.fn(async () => {}) }));

import {
  RESET_COPY,
  canConfirm,
  confirmError,
  extraWarnings,
  filesPendingText,
  isEmptyPreview,
  lastResetBySemester,
  lastResetText,
  pendingResets,
  previewLines,
  resultMessage,
  type ResetItem,
} from "@/lib/semesterReset";
import {
  ACCOUNT_GONE_MESSAGE,
  CLEAN_WAIT_MS,
  clearSignInNotice,
  isAccountGone,
  peekSignInNotice,
  resetAccountGoneForTest,
  signOutGone,
  subscribeSignInNotice,
} from "@/lib/accountGone";
import { logoutAndClear } from "@/offline/logout";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");

const item = (id: number, semesterId: number, extra: Partial<ResetItem> = {}): ResetItem => ({
  id, semesterId, semesterName: "1st Semester 2091-2092", status: "DONE", directorName: "Dir. Test",
  startedAt: "2091-12-07T09:00:00", finishedAt: "2091-12-07T09:01:00", filesTotal: 3, filesFailed: 0, ...extra,
});

describe("the RESET word", () => {
  it("must be exactly RESET, like the server", () => {
    expect(canConfirm("RESET")).toBe(true);
    for (const w of ["reset", "Reset", " RESET", "RESET ", "", "RESETT", "DELETE"]) expect(canConfirm(w)).toBe(false);
  });

  it("explains a near miss without nagging while typing", () => {
    expect(confirmError("")).toBeUndefined();
    expect(confirmError("RES")).toBeUndefined();
    expect(confirmError("RESET")).toBeUndefined();
    expect(confirmError("reset")).toMatch(/capital letters/);
    expect(confirmError("RESET ")).toMatch(/no spaces/);
  });
});

describe("the reset dialog copy", () => {
  it("follows the plan: cannot be undone, what is kept, and a backup first", () => {
    expect(RESET_COPY.title("2nd Semester 2091-2092")).toBe("Reset data of 2nd Semester 2091-2092?");
    expect(RESET_COPY.cannotUndo).toBe("This cannot be undone.");
    expect(RESET_COPY.kept).toMatch(/Coordinator accounts, other semesters and the semester itself are kept/);
    expect(RESET_COPY.backupTitle).toBe("Take a backup first.");
    expect(RESET_COPY.backup).toMatch(/back up the database/);
    expect(RESET_COPY.confirmLabel).toBe("Type RESET to confirm");
    expect(RESET_COPY.builtIns).toMatch(/created again, empty/);
  });

  it("adds a red line for the default semester and for students with submitted files", () => {
    expect(extraWarnings({ isDefault: false, studentsWithFiles: 0 })).toEqual([]);
    expect(extraWarnings({ isDefault: true, studentsWithFiles: 0 })).toEqual([
      "This is the default semester. Coordinators and students open it first.",
    ]);
    const both = extraWarnings({ isDefault: true, studentsWithFiles: 12 });
    expect(both).toHaveLength(2);
    expect(both[1]).toBe("12 students have submitted files. Their files will be deleted too.");
    expect(extraWarnings({ isDefault: false, studentsWithFiles: 1 })[0]).toMatch(/^1 student has submitted files/);
  });

  it("lists the stored files with the other counts", () => {
    const lines = previewLines({ counts: [{ label: "Students (and their accounts)", count: 40 }], files: 7 });
    expect(lines.at(-1)).toEqual({ label: "Stored files", count: 7 });
    expect(isEmptyPreview({ counts: [{ label: "Companies", count: 0 }], files: 0 })).toBe(true);
    expect(isEmptyPreview({ counts: [{ label: "Companies", count: 1 }], files: 0 })).toBe(false);
  });

  it("the dialog cannot close while it runs and the button waits for the word", () => {
    const dialog = read("components/semesters/ResetSemesterDialog.tsx");
    expect(dialog).toMatch(/if \(!next && !running\) onClose\(\)/);
    expect(dialog).toMatch(/disabled=\{!preview \|\| !canConfirm\(word\) \|\| running\}/);
    expect(dialog).toMatch(/\{ confirm: word \}/);
  });
});

describe("after the reset", () => {
  it("says what was deleted", () => {
    const msg = resultMessage({
      resetId: 1, status: "DONE", semesterName: "x", filesTotal: 3, filesDeleted: 3, filesFailed: 0,
      counts: [
        { label: "Students (and their accounts)", count: 40 },
        { label: "Companies", count: 5 },
        { label: "Evaluations", count: 0 },
      ],
    });
    expect(msg).toBe("Reset done: 40 students and 5 other records deleted.");
    expect(resultMessage({ resetId: 2, status: "DONE", semesterName: "x", filesTotal: 0, filesDeleted: 0, filesFailed: 0,
      counts: [{ label: "Students (and their accounts)", count: 1 }, { label: "Submissions", count: 1 }] }))
      .toBe("Reset done: 1 student and 1 other record deleted.");
  });

  it("shows files that couldn't be deleted, with Try again, and the last reset", () => {
    const items = [
      item(1, 10),
      item(2, 10, { status: "FILES_PENDING", filesFailed: 2 }),
      item(3, 11, { status: "RUNNING" }),
      item(4, 12, { status: "FAILED" }),
    ];
    expect(pendingResets(items).map((i) => i.id)).toEqual([2]);
    expect(filesPendingText(items[1])).toBe("2 files from the reset of 1st Semester 2091-2092 couldn't be deleted.");
    const last = lastResetBySemester(items);
    expect(last.get(10)?.id).toBe(2);
    expect(last.has(11)).toBe(false);
    expect(last.has(12)).toBe(false);
    expect(lastResetText(items[0])).toMatch(/^Last reset: Dec 7, 2091 by Dir\. Test$/);
  });

  it("the Semesters row menu has Reset data in red below a divider", () => {
    const page = read("pages/admin/Semesters.tsx");
    expect(page).toMatch(/<DropdownMenuSeparator \/>\s*<DropdownMenuItem\s*variant="destructive"/);
    expect(page).toMatch(/RESET_COPY\.menu/);
    expect(page).toMatch(/retry-files/);
  });
});

describe("a signed-in student whose account is gone", () => {
  const goneError = (header: boolean, status = 401) => {
    const headers = new AxiosHeaders();
    if (header) headers.set("x-auth-error", "ACCOUNT_GONE");
    const response = { status, headers, data: header ? {} : { code: "ACCOUNT_GONE" }, config: {} } as AxiosResponse;
    return new AxiosError("x", "ERR_BAD_REQUEST", undefined, undefined, response);
  };

  beforeEach(() => {
    resetAccountGoneForTest();
    vi.mocked(logoutAndClear).mockClear();
    const store = new Map<string, string>();
    vi.stubGlobal("sessionStorage", {
      getItem: (k: string) => store.get(k) ?? null,
      setItem: (k: string, v: string) => void store.set(k, v),
      removeItem: (k: string) => void store.delete(k),
    });
    vi.stubGlobal("localStorage", { clear: () => {} });
  });

  it("does not wait forever for the device clean-up before going to sign-in", async () => {
    vi.useFakeTimers();
    vi.mocked(logoutAndClear).mockImplementationOnce(() => new Promise<void>(() => {})); // naipit
    const go = vi.fn();
    const done = signOutGone(go);
    await vi.advanceTimersByTimeAsync(CLEAN_WAIT_MS);
    await done;
    expect(go).toHaveBeenCalledWith("/login");
    expect(peekSignInNotice()).toBe(ACCOUNT_GONE_MESSAGE);
    vi.useRealTimers();
  });

  it("is recognised only on a 401 with ACCOUNT_GONE", () => {
    expect(isAccountGone(goneError(true))).toBe(true);
    expect(isAccountGone(goneError(false))).toBe(true);
    expect(isAccountGone(goneError(true, 403))).toBe(false);
    expect(isAccountGone(new AxiosError("x", "ERR_NETWORK"))).toBe(false);
    expect(isAccountGone(new Error("x"))).toBe(false);
  });

  it("signs out once, clears the device data, and the sign-in page says to sign in again (once)", async () => {
    const go = vi.fn();
    await Promise.all([signOutGone(go), signOutGone(go)]);
    expect(logoutAndClear).toHaveBeenCalledTimes(1);
    expect(go).toHaveBeenCalledTimes(1);
    expect(go).toHaveBeenCalledWith("/login");
    expect(peekSignInNotice()).toBe(ACCOUNT_GONE_MESSAGE);
    // the page is told even when it was already open
    let told = 0;
    const off = subscribeSignInNotice(() => told++);
    clearSignInNotice();
    expect(told).toBe(1);
    off();
    expect(peekSignInNotice()).toBeUndefined();
    resetAccountGoneForTest();
    await signOutGone(go);
    expect(peekSignInNotice()).toBe(ACCOUNT_GONE_MESSAGE);
    expect(ACCOUNT_GONE_MESSAGE).toBe("Please sign in again.");
    clearSignInNotice();
    expect(peekSignInNotice()).toBeUndefined();
  });

  it("the API client installs the handler and the sign-in page shows the notice", () => {
    expect(read("lib/api.ts")).toMatch(/if \(isAccountGone\(error\)\) void signOutGone\(\)/);
    const login = read("pages/Login.tsx");
    expect(login).toMatch(/useSyncExternalStore\(subscribeSignInNotice, peekSignInNotice/);
    expect(login.match(/clearSignInNotice\(\);/g)).toHaveLength(2);
    expect(login).toMatch(/: signInNotice/);
  });
});
