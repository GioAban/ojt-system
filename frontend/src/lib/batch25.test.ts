/// <reference types="node" />
// Batch 25: name plate sa Profile ng student. Gawa-gawang pangalan lang.
import { readFileSync, existsSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import {
  PLATE_LOGO, PLATE_LOGO_ALT, PLATE_NAME_MAX, PLATE_NAME_MIN_PX, PLATE_NAME_TWO_LINE_MAX, formatPlateName,
  plateNameFontSize, plateNameSize, plateView,
} from "@/lib/plateName";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const read = (f: string) => readFileSync(join(SRC, f), "utf8");

describe("formatPlateName", () => {
  it("normal: SURNAME, Given M.", () => {
    expect(formatPlateName({ firstname: "Lorenzo", lastname: "Abad", middleInitial: "T" })).toBe("ABAD, Lorenzo T.");
    expect(formatPlateName({ firstname: "Lorenzo", lastname: "Abad", middleInitial: "t." })).toBe("ABAD, Lorenzo T.");
  });

  it("no middle name", () => {
    expect(formatPlateName({ firstname: "Lorenzo", lastname: "Abad", middleInitial: null })).toBe("ABAD, Lorenzo");
    expect(formatPlateName({ firstname: "Lorenzo", lastname: "Abad", middleInitial: "  " })).toBe("ABAD, Lorenzo");
  });

  it("two given names and a two-word surname", () => {
    expect(formatPlateName({ firstname: "Juan  Carlo", lastname: "dela Cruz", middleInitial: "R" }))
      .toBe("DELA CRUZ, Juan Carlo R.");
  });

  it("hyphenated, lower-case and ALL-CAPS input", () => {
    expect(formatPlateName({ firstname: "mary-ann", lastname: "santos-reyes", middleInitial: "b" }))
      .toBe("SANTOS-REYES, Mary-Ann B.");
    expect(formatPlateName({ firstname: "MARIA CLARA", lastname: "Lim" })).toBe("LIM, Maria Clara");
    expect(formatPlateName({ firstname: "rose o'neil", lastname: "Go" })).toBe("GO, Rose O'Neil");
  });

  it("keeps mixed case and short capital initials as typed", () => {
    expect(formatPlateName({ firstname: "McArthur", lastname: "Tan" })).toBe("TAN, McArthur");
    expect(formatPlateName({ firstname: "JC", lastname: "Tan" })).toBe("TAN, JC");
  });

  it("moves a suffix after the middle initial, wherever it was typed", () => {
    expect(formatPlateName({ firstname: "Juan Jr.", lastname: "Dela Cruz", middleInitial: "T" }))
      .toBe("DELA CRUZ, Juan T. Jr.");
    expect(formatPlateName({ firstname: "Juan", lastname: "Dela Cruz jr", middleInitial: "T" }))
      .toBe("DELA CRUZ, Juan T. Jr.");
    expect(formatPlateName({ firstname: "Jose", lastname: "Rizal, III" })).toBe("RIZAL, Jose III");
    expect(formatPlateName({ firstname: "Pedro sr", lastname: "Ramos" })).toBe("RAMOS, Pedro Sr.");
    // Isang salita lang: hindi suffix ("V" na pangalan)
    expect(formatPlateName({ firstname: "V", lastname: "Ramos" })).toBe("RAMOS, V");
  });

  it("empty parts never leave a stray comma or 'null'", () => {
    expect(formatPlateName({ firstname: "", lastname: "Abad", middleInitial: null })).toBe("ABAD");
    expect(formatPlateName({ firstname: "Lorenzo", lastname: "  ", middleInitial: "T" })).toBe("Lorenzo T.");
    expect(formatPlateName({ firstname: null, lastname: null, middleInitial: null, studentNumber: "2099-0001" }))
      .toBe("2099-0001");
    expect(formatPlateName({})).toBe("");
    expect(formatPlateName({ firstname: "Ana", lastname: "Uy" })).not.toMatch(/null|undefined|,\s*$/);
  });
});

describe("the plate states", () => {
  const base = {
    studentNumber: "2099-0001",
    firstname: "Lorenzo",
    lastname: "Abad",
    details: { middleInitial: "T" },
    plate: { programName: "Bachelor of Science in Information Technology", collegeName: "College of Testing" },
  };

  it("full", () => {
    expect(plateView(base)).toEqual({
      name: "ABAD, Lorenzo T.",
      collegeName: "College of Testing",
      programName: "BACHELOR OF SCIENCE IN INFORMATION TECHNOLOGY",
    });
  });

  it("missing middle name", () => {
    expect(plateView({ ...base, details: { middleInitial: null } }).name).toBe("ABAD, Lorenzo");
  });

  it("missing program or college hides that line; an old cached profile has neither", () => {
    expect(plateView({ ...base, plate: { programName: " ", collegeName: "College of Testing" } }).programName).toBeNull();
    expect(plateView({ ...base, plate: { programName: "X", collegeName: null } }).collegeName).toBeNull();
    const old = plateView({ ...base, plate: undefined });
    expect(old.programName).toBeNull();
    expect(old.collegeName).toBeNull();
  });

  it("a long name is kept whole (the plate wraps it)", () => {
    const v = plateView({
      ...base,
      firstname: "Maria Concepcion Esperanza Victoria",
      lastname: "Villanueva-Santiago de los Reyes",
    });
    expect(v.name).toBe("VILLANUEVA-SANTIAGO DE LOS REYES, Maria Concepcion Esperanza Victoria T.");
    const plate = read("components/profile/NamePlate.tsx");
    expect(plate).toMatch(/break-words/);
    expect(plate).toMatch(/\[overflow-wrap:anywhere\]/);
  });
});

describe("the size of the name", () => {
  it("is the sample's size for a normal name and shrinks a little to stay on one line", () => {
    expect(plateNameSize("ABAN, Giobet T.")).toBe(PLATE_NAME_MAX);
    expect(plateNameSize("MENDOZA, Rosa")).toBe(PLATE_NAME_MAX);
    const medium = plateNameSize("DELA CRUZ, Juan Carlo R.");
    expect(medium).toBeLessThan(PLATE_NAME_MAX);
    expect(medium).toBeGreaterThanOrEqual(4.6);
  });

  it("puts a long name on two lines, never bigger than the two-line maximum, and never below 15 px", () => {
    const long = plateNameSize("VILLANUEVA-SANTIAGO, Maria Concepcion D. Jr.");
    expect(long).toBeLessThanOrEqual(PLATE_NAME_TWO_LINE_MAX);
    expect(long).toBeGreaterThan(4.6);
    // Kasya sa isa o dalawang linya (~0.58 em bawat titik, ~68 cqw na puwang), hanggang sa 15 px na minimum
    for (let n = 5; n <= 120; n += 5) {
      const size = plateNameSize("X".repeat(n));
      const lines = 68 / (0.58 * n) >= 4.6 ? 1 : 2;
      expect(size * 0.58 * n).toBeLessThanOrEqual(lines * 68 + 0.01);
    }
    expect(plateNameFontSize("ABAN, Giobet T.")).toBe("max(15px, 7.6cqw)");
    expect(read("components/profile/NamePlate.tsx")).toMatch(/style=\{\{ fontSize: plateNameFontSize\(v\.name\) \}\}/);
  });
});

describe("the plate on the page", () => {
  it("uses the existing university logo with its alt text, large on the left across both bands (no tile)", () => {
    expect(PLATE_LOGO).toBe("/logos/ucu-letterhead.png");
    expect(existsSync(join(SRC, "..", "public", PLATE_LOGO))).toBe(true);
    expect(PLATE_LOGO_ALT).toBe("Urdaneta City University logo");
    const plate = read("components/profile/NamePlate.tsx");
    expect(plate).toMatch(/<img\s+src=\{PLATE_LOGO\}\s+alt=\{PLATE_LOGO_ALT\}\s+className="[^"]*absolute left-\[4\.5cqw\] top-\[3\.2cqw\] h-\[19\.5cqw\]/);
    expect(plate).not.toMatch(/bg-white p-1/);
  });

  it("keeps the sample's proportions by sizing everything to the plate's width, with readable minimums", () => {
    const plate = read("components/profile/NamePlate.tsx");
    expect(plate).toMatch(/className="@container/);
    expect(plate).toMatch(/min-h-\[10\.5cqw\][^"]*bg-plate-navy/); // ~40% navy
    expect(plate).toMatch(/min-h-\[14\.5cqw\]/); // ~60% white
    expect(plate).toMatch(/p-\[2\.2cqw\]/); // thick frame
    const mins = [...plate.matchAll(/text-\[length:max\((\d+)px,/g)].map((m) => Number(m[1]));
    expect(mins.length).toBe(4);
    for (const min of mins) expect(min).toBeGreaterThanOrEqual(10);
    expect(PLATE_NAME_MIN_PX).toBe(15);
  });

  it("the name is the page heading and Profile is a small label", () => {
    const plate = read("components/profile/NamePlate.tsx");
    expect(plate).toMatch(/<h1\s+id="plate-name"/);
    expect(plate).toMatch(/aria-labelledby="plate-name"/);
    const page = read("pages/Profile.tsx");
    expect(page).not.toMatch(/<h1/);
    expect(page).toMatch(/<p className="[^"]*text-muted-foreground">Profile<\/p>/);
    expect(page).toMatch(/<NamePlate profile=\{profile\} \/>/);
    // ang status row ay nasa ilalim ng plate
    expect(page.indexOf("<NamePlate")).toBeLessThan(page.indexOf("statusTone(profile.status)"));
  });

  it("the navy is one theme colour (#273F89), the same in light and dark", () => {
    const css = read("index.css");
    expect(css.match(/--plate-navy:/g)).toHaveLength(1);
    expect(css).toMatch(/--plate-navy: #273F89;/);
    expect(css).toMatch(/--color-plate-navy: var\(--plate-navy\);/);
    expect(read("components/profile/NamePlate.tsx")).toMatch(/bg-plate-navy/);
    expect(read("components/profile/NamePlate.tsx")).not.toMatch(/#[0-9a-fA-F]{3,6}\b/);
  });
});
