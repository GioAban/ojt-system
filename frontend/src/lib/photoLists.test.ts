/// <reference types="node" />
// Ang photo ng student sa mga listahan ng coordinator: pang-display lang, kinukuha kapag nasa screen, sa pila (4).
import { readFileSync, readdirSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const get = vi.fn();
vi.mock("@/lib/api", () => ({ default: { get: (...args: unknown[]) => get(...args) } }));

import {
  LAZY_MARGIN, MAX_PARALLEL, RETRY_AFTER_MS, loadPhotoUrl, observeVisible, photoQueueState,
} from "@/hooks/usePhotoUrl";
import { ListAvatarView, StudentListAvatar } from "@/components/students/StudentPhoto";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");
const INITIALS = createElement("span", { className: "initials h-8 w-8" }, "JD");
const tick = () => new Promise((r) => setTimeout(r, 0));

let n = 0;
/** Bagong path bawat test (ang cache ay pang-module, gaya sa app) */
const path = () => `/coordinator/student-management/${1000 + ++n}/photo`;

beforeEach(() => {
  get.mockReset();
  vi.stubGlobal("localStorage", { getItem: (k: string) => (k === "token" ? "token-lists" : null) });
  let made = 0;
  vi.spyOn(URL, "createObjectURL").mockImplementation(() => `blob:list-${++made}`);
  vi.spyOn(URL, "revokeObjectURL").mockImplementation(() => {});
});
afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("load protection", () => {
  it(`at most ${MAX_PARALLEL} photo requests at the same time across the page`, async () => {
    const pending: (() => void)[] = [];
    get.mockImplementation(() => new Promise((resolve) => pending.push(() => resolve({ data: new Blob(["j"]) }))));
    const paths = Array.from({ length: 10 }, path);
    const all = paths.map((p) => loadPhotoUrl(p, "v1"));
    // Ang parehong student at version habang naghihintay: walang dagdag na request
    loadPhotoUrl(paths[9], "v1");
    expect(MAX_PARALLEL).toBe(4);
    expect(get).toHaveBeenCalledTimes(4);
    expect(photoQueueState()).toEqual({ running: 4, waiting: 6 });

    pending.shift()!();
    await tick();
    expect(get).toHaveBeenCalledTimes(5);
    expect(photoQueueState()).toEqual({ running: 4, waiting: 5 });

    while (pending.length) {
      pending.shift()!();
      await tick();
    }
    const urls = await Promise.all(all);
    expect(urls.every((u) => u?.startsWith("blob:"))).toBe(true);
    expect(get).toHaveBeenCalledTimes(10); // isa bawat student at version
    expect(photoQueueState()).toEqual({ running: 0, waiting: 0 });
  });

  it("a failure keeps the initials and is retried later, not in a loop", async () => {
    const p = path();
    get.mockRejectedValue(new Error("offline"));
    let now = 1_000_000;
    vi.spyOn(Date, "now").mockImplementation(() => now);
    expect(await loadPhotoUrl(p, "v1")).toBeNull();
    expect(get).toHaveBeenCalledTimes(1);
    // Agad ulit (hal. muling pagpasok sa screen): walang request
    for (let i = 0; i < 5; i++) expect(await loadPhotoUrl(p, "v1")).toBeNull();
    expect(get).toHaveBeenCalledTimes(1);
    // Pagkalipas ng RETRY_AFTER_MS: isang bagong subok
    now += RETRY_AFTER_MS + 1;
    get.mockResolvedValue({ data: new Blob(["j"]) });
    expect(await loadPhotoUrl(p, "v1")).toMatch(/^blob:/);
    expect(get).toHaveBeenCalledTimes(2);
    // Isang bagong photo (ibang version) ay hindi naaapektuhan ng lumang pagkabigo
    expect(RETRY_AFTER_MS).toBe(30_000);
  });

  it("a new version is fetched once and the old blob URL is revoked", async () => {
    const p = path();
    get.mockResolvedValue({ data: new Blob(["j"]) });
    const first = await loadPhotoUrl(p, "v1");
    await loadPhotoUrl(p, "v1");
    const second = await loadPhotoUrl(p, "v2");
    expect(get).toHaveBeenCalledTimes(2);
    expect(second).not.toBe(first);
    expect(URL.revokeObjectURL).toHaveBeenCalledWith(first);
  });
});

describe("lazy loading", () => {
  it("calls back only when the row comes on screen (with a small margin) and stops on cleanup", () => {
    const made: { cb: (e: { isIntersecting: boolean }[]) => void; margin?: string; observed: unknown[]; off: boolean }[] = [];
    vi.stubGlobal("IntersectionObserver", class {
      rec: (typeof made)[number];
      constructor(cb: (e: { isIntersecting: boolean }[]) => void, opts?: { rootMargin?: string }) {
        this.rec = { cb, margin: opts?.rootMargin, observed: [], off: false };
        made.push(this.rec);
      }
      observe(el: unknown) { this.rec.observed.push(el); }
      disconnect() { this.rec.off = true; }
    });
    const seen = vi.fn();
    const el = {} as Element;
    const stop = observeVisible(el, seen);
    expect(made).toHaveLength(1);
    expect(made[0].margin).toBe(LAZY_MARGIN);
    expect(LAZY_MARGIN).toBe("200px");
    expect(made[0].observed).toEqual([el]);
    made[0].cb([{ isIntersecting: false }]);
    expect(seen).not.toHaveBeenCalled();
    made[0].cb([{ isIntersecting: true }]);
    expect(seen).toHaveBeenCalledTimes(1);
    stop();
    expect(made[0].off).toBe(true);
  });

  it("the list hook loads only after the row was seen, and never without a version", () => {
    const hook = read("hooks/usePhotoUrl.ts");
    expect(hook).toContain("if (!path || !version || seen === 0) return;");
    expect(hook).toContain("return observeVisible(el, () => setSeen((n) => n + 1));");
    expect(read("components/students/StudentPhoto.tsx"))
      .toContain("useLazyPhotoUrl(photoVersion ? coordinatorPhotoPath(studentId) : null, photoVersion ?? null)");
  }, 30_000);
});

describe("the avatar in rows and cards", () => {
  it("shows the initials first, without a request, even when the student has a photo", () => {
    const html = renderToStaticMarkup(createElement(StudentListAvatar, {
      studentId: 5, photoVersion: "v1", className: "h-8 w-8", fallback: INITIALS,
    }));
    expect(html).toBe('<span class="inline-flex shrink-0" aria-hidden="true"><span class="initials h-8 w-8">JD</span></span>');
    expect(renderToStaticMarkup(createElement(StudentListAvatar, {
      studentId: 5, photoVersion: null, className: "h-8 w-8", fallback: INITIALS,
    }))).toContain(">JD<");
    expect(get).not.toHaveBeenCalled();
  });

  it("swaps to the photo once it has loaded, the same size as the initials", () => {
    const html = renderToStaticMarkup(createElement(ListAvatarView, { url: "blob:x", className: "h-7 w-7", fallback: INITIALS }));
    expect(html).toContain('<img src="blob:x" alt="" draggable="false" class="shrink-0 rounded-full bg-muted object-cover h-7 w-7"/>');
    expect(html).not.toContain("JD");
  });

  it("is display only: no button, role, tabindex or click of its own; the row or card keeps its click", () => {
    for (const url of [null, "blob:x"]) {
      const html = renderToStaticMarkup(createElement(ListAvatarView, { url, className: "h-8 w-8", fallback: INITIALS }));
      expect(html).not.toMatch(/<button|role=|tabindex|onclick|cursor-|<a /i);
      expect(html).toContain('aria-hidden="true"');
    }
    const p = read("components/students/StudentPhoto.tsx");
    const view = p.slice(p.indexOf("export function ListAvatarView"), p.indexOf("export function RemoveStudentPhoto"));
    expect(view).not.toMatch(/onClick|ViewablePhoto|PhotoViewerDialog|tabIndex/);

    const subs = read("pages/coordinator/RequirementSubmissions.tsx");
    // Ang hanay sa kaliwa at ang card sa kanan: ang avatar ay nasa loob ng dating button ng hanay/card
    expect(subs.match(/<StudentListAvatar /g)).toHaveLength(2);
    expect(subs).toMatch(/onClick=\{\(\) => setSelectedId\(s\.studentId\)\}[\s\S]{0,700}<StudentListAvatar studentId=\{s\.studentId\} photoVersion=\{s\.photoVersion\} className="h-8 w-8"/);
    expect(subs).toMatch(/onClick=\{\(\) => setSelectedId\(s\.studentId\)\}[\s\S]{0,700}<StudentListAvatar studentId=\{s\.studentId\} photoVersion=\{s\.photoVersion\}\s+className="h-7 w-7"/);
    // Ang modal ay nasa header lang ng napiling student
    expect(subs.match(/<StudentPhotoAvatar/g)).toHaveLength(1);
  }, 30_000);
});

describe("privacy", () => {
  it("only the coordinator's photo helpers use the coordinator photo path; no student screen, export, PDF, report or notification", () => {
    const users = files(SRC).filter((f) => !f.endsWith(".test.ts") && /coordinatorPhotoPath|student-management\/\$\{[^}]+\}\/photo/.test(readFileSync(f, "utf8")))
      .map((f) => f.slice(SRC.length).replace(/\\/g, "/")).sort();
    expect(users).toEqual(["components/students/StudentPhoto.tsx", "lib/studentPhoto.ts"]);
    const noPhoto = files(SRC).filter((f) => {
      const rel = f.slice(SRC.length).replace(/\\/g, "/");
      return !f.endsWith(".test.ts") && (/^pages\/student\//.test(rel) || /^components\/(reports|companies|company-info|directory)\//.test(rel)
        || /^lib\/(report|annualReport|hteReport|listTemplates|.*[Ee]xcel|.*[Pp]df)/.test(rel) || /Notification/.test(rel));
    });
    expect(noPhoto.length).toBeGreaterThan(20);
    for (const f of noPhoto) expect(readFileSync(f, "utf8"), f).not.toMatch(/usePhotoUrl|useLazyPhotoUrl|StudentListAvatar|StudentPhotoAvatar|photoVersion/);
  }, 30_000);
});

function files(dir: string): string[] {
  const out: string[] = [];
  for (const e of readdirSync(dir, { withFileTypes: true })) {
    const p = join(dir, e.name);
    if (e.isDirectory()) out.push(...files(p));
    else if (/\.(ts|tsx)$/.test(e.name)) out.push(p);
  }
  return out;
}
