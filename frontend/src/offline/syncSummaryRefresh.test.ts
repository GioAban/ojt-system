// Ang buod ng naghihintay ay binabasa ulit kapag may humiling habang nagbabasa pa (hal. naipadala ang comment
// habang binabasa pa ang lumang listahan): hindi naiiwan ang lumang bilang.
import { describe, expect, it, vi } from "vitest";

const reads: ((v: { id: string }[]) => void)[] = [];
vi.mock("@/offline/drafts", () => ({
  pendingDrafts: vi.fn(() => new Promise((resolve) => reads.push(resolve))),
}));
vi.mock("@/offline/session", () => ({ currentOwner: () => "coord@example.test" }));

import { pendingDrafts } from "@/offline/drafts";
import { refreshSyncSummary, syncSummary } from "@/offline/syncSummary";

describe("sync summary refresh", () => {
  it("reads again when asked during a read, so a sent change does not linger", async () => {
    const first = refreshSyncSummary();
    // Naipadala ang comment habang binabasa pa ang listahan (na may comment pa)
    const second = refreshSyncSummary();
    const third = refreshSyncSummary();
    expect(pendingDrafts).toHaveBeenCalledTimes(1);
    reads[0]([{ id: "comment" }]);
    await first;
    // Isang dagdag na pagbasa lang para sa lahat ng humiling habang nagbabasa
    await vi.waitFor(() => expect(pendingDrafts).toHaveBeenCalledTimes(2));
    reads[1]([]);
    await second;
    await third;
    expect(syncSummary.get().drafts).toEqual([]);
    expect(pendingDrafts).toHaveBeenCalledTimes(2);
  });
});
