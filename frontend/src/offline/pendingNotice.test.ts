/// <reference types="node" />
// Ang "waiting to be sent" sa ConnectionStatus: lumalabas lang kapag offline, kapag lampas 3 s ang paghihintay,
// o kapag hindi naipadala. Online at mabilis na pagpapadala: walang abiso at walang kislap.
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import {
  PENDING_GRACE_MS, msUntilNotice, showPendingNotice, waitedTooLong, type PendingLike,
} from "@/offline/pendingNotice";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");

/**
 * Kapareho ng ginagawa ng ConnectionStatus: ang nakikita ay kinukuwenta sa bawat "render" (kapag nagbago ang
 * listahan o ang koneksyon) at sa timer na itinatakda ng msUntilNotice. Itinatala ang bawat pagbabago ng
 * nakikita para makita kung may kislap.
 */
function indicator() {
  let online = true;
  let pending: PendingLike[] = [];
  let shown = false;
  let timer: ReturnType<typeof setTimeout> | null = null;
  const changes: { at: number; shown: boolean; count: number }[] = [];
  function render() {
    const next = showPendingNotice(online, pending, Date.now(), shown);
    if (next !== shown) {
      shown = next;
      changes.push({ at: Date.now(), shown, count: pending.length });
    }
    if (timer) clearTimeout(timer);
    timer = null;
    if (online && !shown) {
      const wait = msUntilNotice(pending, Date.now());
      if (wait !== null) timer = setTimeout(render, wait);
    }
  }
  return {
    get shown() { return shown; },
    get count() { return shown ? pending.length : 0; },
    changes,
    /** Na-save sa device (hal. ang comment na tinatype, o ang nakapila) */
    save(id: string, extra: Partial<PendingLike> = {}) {
      pending = [...pending.filter((p) => (p as PendingLike & { id: string }).id !== id),
        { id, updatedAt: Date.now(), ...extra } as PendingLike & { id: string }];
      render();
    },
    /** Naipadala at tinanggap ng server: inalis sa device */
    sent(id: string) {
      pending = pending.filter((p) => (p as PendingLike & { id: string }).id !== id);
      render();
    },
    setOnline(v: boolean) { online = v; render(); },
  };
}

beforeEach(() => {
  vi.useFakeTimers();
  vi.setSystemTime(new Date("2026-12-12T09:00:00Z"));
});
afterEach(() => {
  vi.useRealTimers();
});

describe("waiting-to-be-sent notice", () => {
  it("uses a named 3 second grace period", () => {
    expect(PENDING_GRACE_MS).toBe(3000);
    const t = Date.now();
    expect(waitedTooLong({ updatedAt: t - 2999 }, t)).toBe(false);
    expect(waitedTooLong({ updatedAt: t - 3000 }, t)).toBe(true);
    expect(waitedTooLong({ updatedAt: null }, t)).toBe(true);
  });

  it("never shows when online and the send finishes within the grace period", () => {
    const ind = indicator();
    for (const ms of [50, 400, 1500, 2999]) {
      ind.save("comment");
      // Bawat ms ay tinitingnan: hindi kailanman lumabas
      for (let i = 0; i < ms; i++) {
        vi.advanceTimersByTime(1);
        expect(ind.shown).toBe(false);
      }
      ind.sent("comment");
      vi.advanceTimersByTime(10_000);
      expect(ind.shown).toBe(false);
    }
    expect(ind.changes).toEqual([]);
  });

  it("shows after 3 s when the send is still pending, with the right count, and clears when sent", () => {
    const ind = indicator();
    const start = Date.now();
    ind.save("comment");
    vi.advanceTimersByTime(2999);
    expect(ind.shown).toBe(false);
    vi.advanceTimersByTime(1);
    expect(ind.shown).toBe(true);
    expect(ind.count).toBe(1);
    expect(ind.changes[0]).toEqual({ at: start + 3000, shown: true, count: 1 });
    vi.advanceTimersByTime(1000);
    ind.sent("comment");
    expect(ind.shown).toBe(false);
    expect(ind.changes.map((c) => c.shown)).toEqual([true, false]);
  });

  it("shows at once when offline, with the count", () => {
    const ind = indicator();
    ind.setOnline(false);
    expect(ind.shown).toBe(false);
    ind.save("comment");
    expect(ind.shown).toBe(true);
    expect(ind.count).toBe(1);
    // Ilang segundong offline, saka bumalik ang koneksyon: nakikita pa rin hanggang maipadala
    vi.advanceTimersByTime(5000);
    ind.setOnline(true);
    expect(ind.shown).toBe(true);
    ind.sent("comment");
    expect(ind.shown).toBe(false);
  });

  it("shows a failed send at once and clears after a successful retry", () => {
    const ind = indicator();
    ind.save("upload-1", { failed: true });
    expect(ind.shown).toBe(true);
    expect(ind.count).toBe(1);
    // Uulitin: ang dahilan ay inaalis at ipinapadala ulit; tinanggap
    ind.save("upload-1", { failed: false });
    ind.sent("upload-1");
    expect(ind.shown).toBe(false);
  });

  it("counts every waiting change, including ones still in their grace period", () => {
    const ind = indicator();
    ind.save("weekly");
    vi.advanceTimersByTime(1000);
    ind.save("dtr");
    vi.advanceTimersByTime(1000);
    ind.save("comment");
    expect(ind.shown).toBe(false);
    // Ang weekly ang unang lumampas (3 s mula nang i-save): makikita ang lahat ng 3
    vi.advanceTimersByTime(1000);
    expect(ind.shown).toBe(true);
    expect(ind.count).toBe(3);
    // Naipadala ang isa: nananatili ang abiso para sa natitirang 2 (hindi nawawala at bumabalik)
    ind.sent("weekly");
    expect(ind.shown).toBe(true);
    expect(ind.count).toBe(2);
    ind.sent("dtr");
    ind.sent("comment");
    expect(ind.shown).toBe(false);
  });

  it("does not flicker at the boundary", () => {
    const ind = indicator();
    // Naipadala 1 ms bago ang dulo ng palugit: walang lumabas
    ind.save("a");
    vi.advanceTimersByTime(PENDING_GRACE_MS - 1);
    ind.sent("a");
    vi.advanceTimersByTime(PENDING_GRACE_MS * 2);
    expect(ind.changes).toEqual([]);
    // Eksakto sa dulo: lumabas nang isang beses at nanatili hanggang maipadala (hindi lumabas-nawala-lumabas)
    ind.save("b");
    vi.advanceTimersByTime(PENDING_GRACE_MS);
    for (let i = 0; i < 500; i++) {
      vi.advanceTimersByTime(10);
      expect(ind.shown).toBe(true);
    }
    // Bagong pagbabago habang nakikita: hindi ito nawawala at hindi bumabalik ang palugit
    ind.save("c");
    expect(ind.shown).toBe(true);
    ind.sent("b");
    ind.sent("c");
    expect(ind.changes.map((c) => c.shown)).toEqual([true, false]);
    // Typing again (each save is fresh): nothing shows while saves keep coming faster than the grace period
    for (let i = 0; i < 20; i++) {
      ind.save("d");
      vi.advanceTimersByTime(PENDING_GRACE_MS - 500);
    }
    ind.sent("d");
    expect(ind.changes.map((c) => c.shown)).toEqual([true, false]);
  });

  it("wakes up exactly at the end of the grace period, or at once if already past it", () => {
    const t = Date.now();
    expect(msUntilNotice([], t)).toBeNull();
    expect(msUntilNotice([{ updatedAt: t - 1000 }, { updatedAt: t - 500 }], t)).toBe(2000);
    expect(msUntilNotice([{ updatedAt: t - 9000 }], t)).toBe(0);
    expect(msUntilNotice([{ updatedAt: t, failed: true }], t)).toBeNull();
  });

  it("is the one shared indicator, and only its display changed", () => {
    const cs = read("components/offline/ConnectionStatus.tsx");
    expect(cs).toContain("const showNotice = showPendingNotice(online, drafts, now, noticeOn);");
    expect(cs).toContain("if (showNotice !== noticeOn) setNoticeOn(showNotice);");
    expect(cs).toMatch(/: pending > 0 && showNotice\s*\? "pending"/);
    expect(cs).toContain("const wait = msUntilNotice(drafts, Date.now());");
    // "All changes synced" lang kapag naipakita ang abiso
    expect(cs).toContain("if (shown && online) {");
    // Offline: sinasabi pa rin kung ilan ang naghihintay (parehong salita)
    expect(cs).toContain('(view === "pending" || (view === "offline" && !shared && pending > 0))');
    expect(cs).toContain('saved on this device and waiting to be sent.');
    // Ang mga comment ay walang sariling tuntunin (iisang indicator para sa lahat)
    for (const f of ["components/PrivateComments.tsx", "components/requirements/PrivateComments.tsx", "offline/useFormDraft.ts",
      "offline/uploadQueue.ts", "offline/draftStore.ts"]) {
      expect(read(f), f).not.toMatch(/PENDING_GRACE_MS|showPendingNotice|pendingNotice/);
    }
    // Pagbasa lang: ang "failed" ay galing sa naitabing dahilan; walang isinusulat
    const drafts = read("offline/drafts.ts");
    expect(drafts).toContain("out.push(r.error ? { ...describe(src, r), failed: true } : describe(src, r));");
  }, 30_000);

  it("does not leave an empty comment waiting after a successful send", () => {
    // Ang sanhi ng "1 change … waiting" pagkatapos mag-comment: ang naibakanteng kahon ay naitatabi bilang draft
    const hook = read("offline/useFormDraft.ts");
    expect(hook).toContain("const clear = useCallback(async (next?: T) => {");
    expect(hook).toContain("baseline.current = next === undefined ? latest.current : JSON.stringify(next);");
    for (const f of ["components/PrivateComments.tsx", "components/requirements/PrivateComments.tsx"]) {
      const src = read(f);
      expect(src, f).toContain('await commentDraft.clear("");');
      expect(src, f).not.toContain("await commentDraft.clear();");
    }
    // Ang naiwan na ng lumang bersyon sa device ay hindi binibilang (pagbasa lang, walang binubura)
    const drafts = read("offline/drafts.ts");
    expect(drafts).toContain('if (src.kind === "comment" && typeof r.data === "string" && r.data.trim() === "") continue;');
  }, 30_000);
});
