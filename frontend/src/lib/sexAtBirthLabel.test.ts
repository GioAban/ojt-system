/// <reference types="node" />
// "Gender" → "Sex at birth": walang label na "Gender" (o "Sex" lang) na nakikita ng tao ang babalik.
// Ang mga identifier (gender, GENDERS, formatGender, noGenderText) ay hindi saklaw; ang field ay "gender" pa rin.
import { readFileSync, readdirSync, statSync } from "node:fs";
import { join, relative } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import { IMPORT_FIELDS, missingRequired } from "@/lib/studentImport";
import { STUDENT_COLUMNS } from "@/components/students/listColumns";
import { noGenderText } from "@/lib/audience";

const SRC = fileURLToPath(new URL("..", import.meta.url));
const BACKEND = fileURLToPath(new URL("../../../backend/src/main/java", import.meta.url));

/** Ang lumang header na tinatanggap pa rin ng importer (hindi label na ipinapakita) */
const ACCEPTED_OLD_HEADERS = /syn\("gender", "gender", "sex", "sex at birth"\)/;

function files(dir: string, ext: RegExp): string[] {
  const out: string[] = [];
  for (const name of readdirSync(dir)) {
    const p = join(dir, name);
    if (statSync(p).isDirectory()) out.push(...files(p, ext));
    else if (ext.test(name) && !name.endsWith(".test.ts")) out.push(p);
  }
  return out;
}

/** Mga linya ng code, walang komento (// at /* … *\/) */
function codeLines(text: string): { n: number; line: string }[] {
  const out: { n: number; line: string }[] = [];
  let inBlock = false;
  text.split(/\r?\n/).forEach((raw, i) => {
    let line = raw;
    if (inBlock) {
      const end = line.indexOf("*/");
      if (end < 0) return;
      line = line.slice(end + 2);
      inBlock = false;
    }
    line = line.replace(/\/\*.*?\*\//g, "");
    const open = line.indexOf("/*");
    if (open >= 0) { line = line.slice(0, open); inBlock = true; }
    line = line.replace(/(^|[^:"'`])\/\/.*$/, "$1");
    if (line.trim()) out.push({ n: i + 1, line });
  });
  return out;
}

/** Mga string literal at JSX text sa isang linya */
function texts(line: string): string[] {
  const out: string[] = [];
  for (const m of line.matchAll(/"((?:[^"\\]|\\.)*)"|'((?:[^'\\]|\\.)*)'|`((?:[^`\\]|\\.)*)`|>([^<>{}]+)</g)) {
    out.push(m[1] ?? m[2] ?? m[3] ?? m[4] ?? "");
  }
  return out;
}

/** Ang mali: "Gender"/"GENDER" bilang salita, "gender" sa isang pangungusap, o "Sex" lang bilang label */
function badText(t: string): boolean {
  if (/\b(Gender|GENDER)\b/.test(t)) return true;
  // "s.gender" sa SQL ay pangalan ng column, hindi label
  if (/\bgender\b/i.test(t.replace(/\.gender\b/g, "")) && /\s/.test(t.trim())) return true;
  return /^\s*(Sex|SEX)\s*:?\s*$/.test(t);
}

function scan(dir: string, ext: RegExp): string[] {
  const hits: string[] = [];
  for (const f of files(dir, ext)) {
    for (const { n, line } of codeLines(readFileSync(f, "utf8"))) {
      if (ACCEPTED_OLD_HEADERS.test(line)) continue;
      if (texts(line).some(badText)) hits.push(`${relative(SRC, f)}:${n}: ${line.trim()}`);
    }
  }
  return hits;
}

describe("Sex at birth label", () => {
  it("no user-visible Gender label in the frontend", () => {
    expect(scan(SRC, /\.(ts|tsx)$/)).toEqual([]);
   }, 30_000);

  it("no user-visible Gender label in backend messages, exports or templates", () => {
    expect(scan(BACKEND, /\.java$/)).toEqual([]);
   }, 30_000);

  it("the checker itself catches the old labels and leaves identifiers alone", () => {
    for (const bad of ['label="Gender"', '{ label: "GENDER" }', "<TableHead>Gender</TableHead>", '"no gender set"', '{ label: "Sex" }']) {
      expect(texts(bad).some(badText), bad).toBe(true);
    }
    for (const ok of ['s.gender', '"gender"', 'GENDERS.map', 'formatGender(x)', '`s:${s.id}:gender`', '"Sex at birth"', '"SEX AT BIRTH"', '"SELECT COALESCE(s.gender, \'\') FROM x"']) {
      expect(texts(ok).some(badText), ok).toBe(false);
    }
  });

  it("labels say Sex at birth", () => {
    expect(IMPORT_FIELDS.find((f) => f.key === "gender")?.label).toBe("Sex at birth");
    expect(missingRequired({ studentNumber: 0 })).toContain("Sex at birth");
    expect(STUDENT_COLUMNS.find((c) => c.key === "gender")?.label).toBe("Sex at birth");
    expect(noGenderText(2)).toBe("2 students have no sex at birth set, so they don't get this requirement.");
  });
});
