/// <reference types="node" />
// Ang photo ng student na nabubuksan nang mas malaki (coordinator): sa drawer at sa mga screen ng review.
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const get = vi.fn();
vi.mock("@/lib/api", () => ({ default: { get: (...args: unknown[]) => get(...args) } }));

import { RETRY_AFTER_MS, loadPhotoUrl } from "@/hooks/usePhotoUrl";
import { StudentPhotoAvatar } from "@/components/students/StudentPhoto";
import { ViewablePhoto } from "@/components/students/StudentPhotoViewer";
import { photoOfLabel, viewPhotoLabel } from "@/lib/studentPhoto";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");
const NAME = "Dela Cruz, Juan";

function avatar(photoVersion: string | null, fallback?: string) {
  return renderToStaticMarkup(createElement(StudentPhotoAvatar, {
    studentId: 7, firstname: "Juan", lastname: "Dela Cruz", name: NAME, photoVersion,
    fallback: fallback ? createElement("span", { className: "own-initials" }, fallback) : undefined,
  }));
}

describe("the avatar is a button only when there is a photo", () => {
  it("with a photo: one button that opens the larger photo", () => {
    const html = renderToStaticMarkup(createElement(ViewablePhoto, { url: "blob:photo", name: NAME, className: "h-10 w-10" }));
    expect(html.match(/<button/g)).toHaveLength(1);
    expect(html).toContain('type="button"');
    expect(html).toContain(`aria-label="${viewPhotoLabel(NAME)}"`);
    expect(viewPhotoLabel(NAME)).toBe("View photo of Dela Cruz, Juan");
    expect(html).toContain('aria-haspopup="dialog"');
    expect(html).toContain('src="blob:photo"');
    expect(html).toContain("cursor-zoom-in");
    expect(html).toContain("focus-visible:ring");
    expect(html).toContain("h-10 w-10");
    expect(html).not.toMatch(/<a |download|target=/); // (ang <link rel="preload"> ay galing sa server render ng React)
  });

  it("without a photo: the initials, not clickable (no button, no role, no hover)", () => {
    const html = avatar(null);
    expect(html).toBe('<span class="relative inline-flex shrink-0 items-center justify-center overflow-hidden rounded-full bg-muted font-medium text-muted-foreground select-none h-14 w-14 text-lg" aria-hidden="true">JD</span>');
    expect(html).not.toMatch(/<button|role=|tabindex|hover:|cursor-|onclick/i);
    // Ang sariling initials ng screen (hal. may kulay sa Submissions) ay ginagamit kapag wala
    expect(avatar(null, "JD")).toBe('<span class="own-initials">JD</span>');
    // Habang kinukuha pa ang photo: initials pa rin, hindi pa button
    expect(avatar("v1")).not.toContain("<button");
    expect(read("components/profile/PhotoAvatar.tsx")).not.toMatch(/hover:|cursor-|onClick|tabIndex/);
  });

  it("the component decides by the loaded photo, and asks for nothing when there is no photo version", () => {
    const p = read("components/students/StudentPhoto.tsx");
    expect(p).toContain("usePhotoUrl(photoVersion ? coordinatorPhotoPath(studentId) : null, photoVersion ?? null)");
    expect(p).toContain("if (url) return <ViewablePhoto url={url} name={name} className={className} />;");
    expect(read("hooks/usePhotoUrl.ts")).toContain("if (!path || !version) return;");
  }, 30_000);
});

describe("the modal", () => {
  const viewer = () => read("components/students/StudentPhotoViewer.tsx");

  it("uses the app's dialog (Esc and a click outside close it, focus stays inside) and returns focus to the avatar", () => {
    const v = viewer();
    expect(v).toContain('from "@/components/ui/dialog"');
    expect(v).not.toMatch(/disablePointerDismissal|onKeyDown|modal=\{false\}|dismissible/);
    expect(v).toContain('<button ref={button} type="button"');
    expect(v).toContain("returnFocus={button}");
    expect(v).toContain("finalFocus={returnFocus}");
    // Sa loob ng drawer o ng "View work" (nested): may sariling backdrop, kaya nagsasara sa pag-click sa labas
    expect(v).toContain("nestedBackdrop");
    expect(read("components/ui/dialog.tsx")).toContain("<DialogOverlay forceRender={nestedBackdrop || undefined} />");
    // Ang shared dialog ay Base UI (Esc, pag-click sa labas, focus trap)
    expect(read("components/ui/dialog.tsx")).toContain('import { Dialog as DialogPrimitive } from "@base-ui/react/dialog"');
  }, 30_000);

  it('is named "Photo of <name>", shows the name and one clear Close button, and nothing else', () => {
    const v = viewer();
    expect(photoOfLabel(NAME)).toBe("Photo of Dela Cruz, Juan");
    expect(v).toContain('<span className="sr-only">Photo of </span>');
    expect(v).toContain("alt={photoOfLabel(name)}");
    expect(v).toContain("<DialogFooter showCloseButton />");
    expect(v).toContain("showCloseButton={false}"); // walang pangalawang X
    expect(read("components/ui/dialog.tsx")).toMatch(/<DialogPrimitive\.Close render=\{<Button variant="outline" \/>\}>\s*Close/);
    expect(v).not.toMatch(/download|href|target=|window\.open|<a |DialogDescription/);
  }, 30_000);

  it("shows the stored 512 px photo scaled to fit (about 400 px on desktop, fits a 360 px phone)", () => {
    const v = viewer();
    expect(v).toContain("width={512} height={512}");
    expect(v).toContain("aspect-square h-auto w-full max-w-[400px]");
    expect(v).toContain('className="sm:max-w-[27rem]"');
    // Ang parehong blob URL ng avatar: walang dagdag na request
    expect(v).toContain("<PhotoViewerDialog open={open} onOpenChange={setOpen} url={url}");
    expect(v).not.toMatch(/usePhotoUrl|@\/lib\/api|axios/);
  }, 30_000);
});

describe("the review screens show the avatar in their header", () => {
  it("Submissions (Initial, Pre-deployment, Post-deployment, evaluations, Weekly report, DTR) and Tracking's View work", () => {
    const subs = read("pages/coordinator/RequirementSubmissions.tsx");
    expect(subs).toContain("lastname={selected.lastname} name={nameOf(selected)} photoVersion={selected.photoVersion}");
    expect(subs).toContain('fallback={<Initials student={selected} className="h-10 w-10 text-sm" />}');
    // Ang mga hanay sa listahan ay initials pa rin (walang photo, walang request)
    expect(subs.match(/<StudentPhotoAvatar/g)).toHaveLength(1);
    // Ang mga hanay ng listahan: display-only na avatar (photoLists.test.ts), initials muna
    expect(subs).toContain("fallback={<Initials student={s} />}");
    const review = read("components/tracking/ReviewDialog.tsx");
    expect(review).toContain("name={studentName} photoVersion={detail?.photoVersion}");
    expect(review.match(/<StudentPhotoAvatar/g)).toHaveLength(1);
    expect(read("types/requirements.ts")).toContain("photoVersion?: string | null;");
    expect(read("types/review.ts")).toContain("photoVersion?: string | null;");
  }, 30_000);
});

describe("one request per user, student and version", () => {
  const tokens = { current: "token-a" };
  let created = 0;
  const revoked: string[] = [];

  beforeEach(() => {
    get.mockReset();
    get.mockImplementation(async () => ({ data: new Blob(["jpeg"], { type: "image/jpeg" }) }));
    created = 0;
    revoked.length = 0;
    vi.stubGlobal("localStorage", { getItem: (k: string) => (k === "token" ? tokens.current : null) });
    vi.spyOn(URL, "createObjectURL").mockImplementation(() => `blob:photo-${++created}`);
    vi.spyOn(URL, "revokeObjectURL").mockImplementation((u: string) => void revoked.push(u));
  });
  afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it("is keyed by the login token and the photo version", async () => {
    const path = "/coordinator/student-management/7/photo";
    tokens.current = "token-a";
    const first = await loadPhotoUrl(path, "v1");
    expect(await loadPhotoUrl(path, "v1")).toBe(first); // ang avatar at ang modal: iisang request
    expect(get).toHaveBeenCalledTimes(1);
    expect(get).toHaveBeenCalledWith(path, { params: { v: "v1" }, responseType: "blob" });

    // Ibang version (bagong photo): bagong request, ang luma ay nire-revoke
    const second = await loadPhotoUrl(path, "v2");
    expect(second).not.toBe(first);
    expect(get).toHaveBeenCalledTimes(2);
    expect(revoked).toEqual([first]);

    // Ibang user sa parehong device: sariling request, hindi ang photo ng nauna
    tokens.current = "token-b";
    const other = await loadPhotoUrl(path, "v2");
    expect(other).not.toBe(second);
    expect(get).toHaveBeenCalledTimes(3);

    // Ibang student: sariling request
    await loadPhotoUrl("/coordinator/student-management/8/photo", "v2");
    expect(get).toHaveBeenCalledTimes(4);
  });

  it("a failed fetch (offline or 404) gives the initials and is tried again later, not at once", async () => {
    const path = "/coordinator/student-management/9/photo";
    let now = 5_000_000;
    vi.spyOn(Date, "now").mockImplementation(() => now);
    get.mockRejectedValueOnce(new Error("offline"));
    expect(await loadPhotoUrl(path, "v1")).toBeNull();
    expect(await loadPhotoUrl(path, "v1")).toBeNull(); // agad ulit: walang request
    expect(get).toHaveBeenCalledTimes(1);
    now += RETRY_AFTER_MS + 1;
    expect(await loadPhotoUrl(path, "v1")).toMatch(/^blob:/);
    expect(get).toHaveBeenCalledTimes(2);
  });
});
