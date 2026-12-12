/// <reference types="node" />
// Batch 38: ang opsyonal na profile photo ng student, may crop.
import { readFileSync, readdirSync, statSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import {
  CANT_OPEN, NOT_AN_IMAGE, ORIGINAL_MAX_BYTES, ORIGINAL_TOO_LARGE, OUTPUT_SIZE, OWN_PHOTO_PATH, UPLOAD_MAX_BYTES,
  clampZoom, coordinatorPhotoPath, drawPlan, initialsOf, originalProblem, rotatedSize, turn,
} from "@/lib/studentPhoto";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");

/** Ilapat ang drawPlan sa isang punto ng orihinal na larawan (gaya ng canvas: scale → translate → rotate) */
function mapPoint(plan: ReturnType<typeof drawPlan>, natural: { width: number; height: number }, px: number, py: number) {
  const x = px + plan.drawX;
  const y = py + plan.drawY;
  const rx = x * Math.cos(plan.radians) - y * Math.sin(plan.radians);
  const ry = x * Math.sin(plan.radians) + y * Math.cos(plan.radians);
  void natural;
  return { x: (rx + plan.translateX) * plan.scale, y: (ry + plan.translateY) * plan.scale };
}

describe("before opening: the original stays on the device", () => {
  it("phone photos of 3 to 10 MB (and up to 30 MB) can be opened; the 5 MB limit is only for the cropped upload", () => {
    for (const mb of [3, 7, 10, 25]) {
      expect(originalProblem({ name: "IMG_0001.HEIC", type: "image/heic", size: mb * 1024 * 1024 })).toBeNull();
    }
    expect(originalProblem({ name: "big.jpg", type: "image/jpeg", size: ORIGINAL_MAX_BYTES + 1 })).toBe(ORIGINAL_TOO_LARGE);
    expect(UPLOAD_MAX_BYTES).toBe(5 * 1024 * 1024);
    expect(OUTPUT_SIZE).toBe(1024);
    // ang server ay may sariling 5 MB (pareho)
    expect(read("../../backend/src/main/java/com/iodev/practicum/service/StudentPhotoImages.java"))
      .toContain("MAX_BYTES = 5 * 1024 * 1024");
  });

  it("only images; some Android pickers give no type, so the name decides then", () => {
    expect(originalProblem({ name: "photo.png", type: "image/png", size: 10 })).toBeNull();
    expect(originalProblem({ name: "photo.webp", type: "", size: 10 })).toBeNull();
    expect(originalProblem({ name: "notes.pdf", type: "application/pdf", size: 10 })).toBe(NOT_AN_IMAGE);
    expect(originalProblem({ name: "notes.txt", type: "", size: 10 })).toBe(NOT_AN_IMAGE);
    expect(CANT_OPEN).toContain("Choose a JPG or PNG");
  });
});

describe("crop, zoom and rotate", () => {
  it("rotates in 90° steps and keeps zoom between 1× and 4×", () => {
    expect(turn(0, 90)).toBe(90);
    expect(turn(0, -90)).toBe(270);
    expect(turn(270, 90)).toBe(0);
    expect(clampZoom(0.5)).toBe(1);
    expect(clampZoom(9)).toBe(4);
    expect(clampZoom(1.234)).toBe(1.23);
    expect(rotatedSize(4032, 3024, 90)).toEqual({ width: 3024, height: 4032 });
    expect(rotatedSize(4032, 3024, 180)).toEqual({ width: 4032, height: 3024 });
  });

  it("draws exactly the chosen square onto the 1024 canvas (no rotation)", () => {
    const natural = { width: 4000, height: 3000 };
    const area = { x: 1000, y: 500, width: 2000, height: 2000 };
    const plan = drawPlan(natural, 0, area);
    expect(mapPoint(plan, natural, 1000, 500)).toEqual({ x: 0, y: 0 });
    expect(mapPoint(plan, natural, 3000, 2500)).toEqual({ x: 1024, y: 1024 });
  });

  it("with a 90° turn, the chosen square of the turned photo fills the canvas", () => {
    const natural = { width: 4000, height: 3000 };
    // Pagkatapos i-rotate ng 90°: 3000 × 4000. Ang crop ay nasa sukat na iyon.
    const area = { x: 0, y: 1000, width: 3000, height: 3000 };
    const plan = drawPlan(natural, 90, area);
    const close = (p: { x: number; y: number }, x: number, y: number) => {
      expect(p.x).toBeCloseTo(x, 6);
      expect(p.y).toBeCloseTo(y, 6);
    };
    // Ang kaliwang itaas ng orihinal (0,0) ay napupunta sa kanang itaas ng naka-rotate: (3000, 0) → wala sa crop (y < 1000)
    close(mapPoint(plan, natural, 0, 0), 1024, -1000 * 1024 / 3000);
    // Ang punto (1000, 0) ng orihinal → (3000, 1000) sa naka-rotate → kanang itaas ng canvas
    close(mapPoint(plan, natural, 1000, 0), 1024, 0);
    // Ang punto (4000, 3000) ng orihinal → (0, 4000) sa naka-rotate → kaliwang ibaba ng canvas
    close(mapPoint(plan, natural, 4000, 3000), 0, 1024);
  });

  it("initials when there is no photo, as today", () => {
    expect(initialsOf("Juan", "Dela Cruz")).toBe("JD");
    expect(initialsOf("", "")).toBe("?");
    expect(OWN_PHOTO_PATH).toBe("/student/profile/photo");
    expect(coordinatorPhotoPath(42)).toBe("/coordinator/student-management/42/photo");
  });
});

describe("where the photo shows, and how it is fetched", () => {
  it("the crop is a lazy chunk with its own CSS, labelled controls and keyboard zoom", () => {
    const card = read("components/profile/ProfilePhotoCard.tsx");
    expect(card).toContain('const PhotoCropDialog = lazy(() => import("@/components/profile/PhotoCropDialog"));');
    expect(card).toContain('accept="image/*"');
    expect(card).not.toContain("capture="); // camera O gallery ang pinipili ng phone
    expect(card).toContain("Optional. Only you and your coordinator can see it.");
    const crop = read("components/profile/PhotoCropDialog.tsx");
    expect(crop).toContain('import "react-easy-crop/react-easy-crop.css";');
    expect(crop).toContain("disableAutomaticStylesInjection");
    expect(crop).toContain('cropShape="round"');
    expect(crop).toContain('<label htmlFor="photo-zoom" className="text-sm font-medium">Zoom</label>');
    expect(crop).toContain("Rotate left");
    expect(crop).toContain("Rotate right");
    expect(crop).toContain('role: "group", "aria-label": "Photo crop area. Use the arrow keys to move, plus and minus to zoom."');
    expect(crop).toMatch(/e\.key === "\+"/);
    expect(crop).toContain("Saving photo…");
    expect(crop).toContain('<p role="alert" className="text-sm text-destructive">{error}</p>');
    // walang ibang lugar na nag-i-import ng react-easy-crop (para manatiling hiwalay na chunk)
    const importers = files(SRC).filter((f) => !f.endsWith(".test.ts") && /from "react-easy-crop"|import "react-easy-crop/.test(readFileSync(f, "utf8")));
    expect(importers.map((f) => f.slice(SRC.length).replace(/\\/g, "/"))).toEqual(["components/profile/PhotoCropDialog.tsx"]);
  });

  it("is fetched with the login (no public link), not kept offline, and separate per user", () => {
    const hook = read("hooks/usePhotoUrl.ts");
    expect(hook).toContain('responseType: "blob"');
    expect(hook).toContain('`${localStorage.getItem("token") ?? ""}|${path}`');
    expect(read("offline/readCache.ts")).toContain('if (config.responseType && config.responseType !== "json") return null;');
  });

  it("shows on the student's Profile, the student's menu, the coordinator's drawer and the review screens only", () => {
    expect(read("pages/Profile.tsx")).toContain("<ProfilePhotoCard firstname={profile.firstname}");
    expect(read("components/UserMenu.tsx")).toContain('usePhotoUrl(isStudent ? OWN_PHOTO_PATH : null, photoVersion)');
    expect(read("components/students/StudentDrawer.tsx")).toContain("<StudentPhotoAvatar studentId={d.student.id}");
    const users = files(SRC).filter((f) => !f.endsWith(".test.ts")
      && /usePhotoUrl\(|useLazyPhotoUrl\(|<PhotoAvatar|StudentPhotoAvatar|StudentListAvatar|ListAvatarView|ViewablePhoto|PhotoViewerDialog/.test(readFileSync(f, "utf8")))
      .map((f) => f.slice(SRC.length).replace(/\\/g, "/")).sort();
    expect(users).toEqual([
      "components/UserMenu.tsx",
      "components/profile/ProfilePhotoCard.tsx",
      "components/students/StudentDrawer.tsx",
      "components/students/StudentPhoto.tsx",
      "components/students/StudentPhotoViewer.tsx",
      // "View work" ng isang student (binubuksan mula sa Tracking); ang grid ng Tracking ay walang photo
      "components/tracking/ReviewDialog.tsx",
      "hooks/usePhotoUrl.ts",
      // Submissions: ang header ng napiling student (may modal) at ang mga hanay at card ng listahan (display lang)
      "pages/coordinator/RequirementSubmissions.tsx",
    ]);
    // Hindi sa reports, exports, PDF, Tracking o sa listahan ng Students
    for (const f of ["pages/coordinator/Students.tsx", "pages/coordinator/Tracking.tsx", "lib/reportExcel.ts", "lib/annualReport.ts"]) {
      expect(read(f)).not.toMatch(/photoVersion|usePhotoUrl|student-photos/);
    }
  }, 30_000);

  it("the coordinator can remove a photo (audited), never upload one", () => {
    const p = read("components/students/StudentPhoto.tsx");
    expect(p).toContain("api.delete(coordinatorPhotoPath(studentId))");
    expect(p).not.toMatch(/api\.(post|put)\(/);
    const labels = read("components/students/AccountPanel.tsx");
    expect(labels).toContain('PHOTO_REMOVED_BY_COORDINATOR: "Profile photo removed by coordinator"');
    expect(labels).toContain('PHOTO_SET: "Added or changed their profile photo"');
  });

  it("the privacy notice mentions the photo; the version is switched in deploy/.env, not in code", () => {
    const notice = read("components/privacy/PrivacyNoticeContent.tsx");
    expect(notice).toContain("A profile photo, if you choose to add one");
    expect(notice).toContain("Remove your profile photo at any time from your Profile");
    expect(read("../../deploy/docker-compose.yml")).toContain("PRIVACY_NOTICE_VERSION: ${PRIVACY_NOTICE_VERSION:-2026-12}");
    expect(read("../../backend/src/main/resources/application.properties"))
      .toContain("app.privacy.notice-version=${PRIVACY_NOTICE_VERSION:2026-12}");
  });
});

function files(dir: string): string[] {
  const out: string[] = [];
  for (const name of readdirSync(dir)) {
    const p = join(dir, name);
    if (statSync(p).isDirectory()) out.push(...files(p));
    else if (/\.(ts|tsx)$/.test(name)) out.push(p);
  }
  return out;
}
