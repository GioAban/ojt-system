import { describe, expect, it } from "vitest";
import {
  ASTERISK_MARKS, buildPsgc, cellText, code10, FOOTNOTE_MARKS, HUC_CORR_EXCEPTIONS, HUC_PROVINCE, hucKey, levelOf,
  parseCsv, rowsFromTable, SPECIAL_GEOGRAPHIC_AREA,
} from "../../scripts/psgc-core.mjs";
import type { IndexFile, ProvinceFile } from "../../scripts/psgc-core.mjs";

/**
 * Batch 29: ang converter ng PSGC (scripts/psgc-core.mjs) sa gawa-gawang hanay, at ang totoong listahan
 * (public/psgc/) kapag naroon na.
 */

const HEADER = "10-digit PSGC,Name,Correspondence Code,Geographic Level,City Class";
const CSV = [
  HEADER,
  "0100000000,Region Demo,,Reg,",
  "0102800000,Pangasinan,,Prov,",
  "0102801000,Asingan,,Mun,",
  "0102801001,Poblacion,,Bgy,",
  "0102802000,City of Urdaneta,,City,CC",
  "0102802001,San Vicente,,Bgy,",
  "0102802002,\"Anonas, East\",,Bgy,",
  "1401100000,Benguet,,Prov,",
  "1401101000,La Trinidad,,Mun,",
  "1401101001,Betag,,Bgy,",
  // HUC na may sariling code
  "1430300000,City of Baguio,,City,HUC",
  "1430300001,Session Road,,Bgy,",
  // NCR (Metro Manila), Manila na may sub-municipality
  "1300000000,National Capital Region (NCR),,Reg,",
  "1380600000,City of Manila,,City,HUC",
  "1380601000,Tondo I/II,,SubMun,",
  "1380601001,Barangay 1,,Bgy,",
  "1381300000,Quezon City,,City,HUC",
  "1381300001,Bagong Silangan,,Bgy,",
  "1381700000,Pateros,,Mun,",
  "1381700001,Aguho,,Bgy,",
].join("\n");

describe("Batch 29: the PSGC converter", () => {
  it("reads codes and levels like the PSA file", () => {
    expect(code10(102801001)).toBe("0102801001");
    expect(code10("1380601001")).toBe("1380601001");
    expect(code10("abc")).toBeNull();
    expect(levelOf("SubMun")).toBe("submunicipality");
    expect(levelOf(" Bgy ")).toBe("barangay");
    expect(hucKey("City of Lapu-Lapu (Opon)")).toBe("lapu-lapu");
    expect(hucKey("Cotabato City")).toBe("cotabato");
    expect(parseCsv('a,"b, c",d\r\n1,"x ""y""",3')).toEqual([["a", "b, c", "d"], ["1", 'x "y"', "3"]]);
  });

  it("groups HUCs under their province, shows NCR as Metro Manila and folds Manila's sub-municipalities", () => {
    const { index, provinceFiles, backend, problems } = buildPsgc(rowsFromTable(parseCsv(CSV)), { version: "TEST Q1" });
    expect(problems).toEqual([]);
    expect(index.version).toBe("TEST Q1");
    expect(index.source).toContain("Philippine Statistics Authority");
    expect(index.provinces.map((p) => p.name)).toEqual(["Benguet", "Metro Manila", "Pangasinan"]);
    const benguet = index.provinces.find((p) => p.name === "Benguet")!;
    expect(benguet.cities.map((c) => c.name)).toEqual(["City of Baguio", "La Trinidad"]);
    const mm = index.provinces.find((p) => p.name === "Metro Manila")!;
    expect(mm.cities.map((c) => c.name)).toEqual(["City of Manila", "Pateros", "Quezon City"]);
    expect(provinceFiles[mm.code].cities["1380600000"]).toEqual([["1380601001", "Barangay 1"]]);
    const pang = provinceFiles["0102800000"].cities["0102802000"];
    expect(pang).toEqual([["0102802002", "Anonas, East"], ["0102802001", "San Vicente"]]);

    // Pareho ang frontend at backend
    const codes = new Set<string>();
    for (const [i, p] of index.provinces.entries()) {
      expect(backend.provinces[i].code).toBe(p.code);
      for (const [j, c] of p.cities.entries()) {
        expect(codes.has(c.code)).toBe(false);
        codes.add(c.code);
        expect(backend.provinces[i].cities[j].barangays).toEqual(provinceFiles[p.code].cities[c.code]);
      }
    }
  });

  // Ang mga tuntunin para sa totoong file (PSGC 2026 Q3); bawat isa ay may pangalan sa psgc-core.mjs
  const H = "10-digit PSGC,Name,Correspondence Code,Geographic Level,City Class";
  const QUEZON = [
    "0400000000,Region IV-A (CALABARZON),040000000,Reg,",
    "0405600000,Quezon,045600000,Prov,",
    "0405601000,Agdangan,045601000,Mun,",
    "0405601001,Binagbag,045601001,Bgy,",
  ];
  const build = (lines: string[], table?: (t: string[][]) => unknown[][]) => {
    const t = parseCsv([H, ...lines].join("\n"));
    return buildPsgc(rowsFromTable((table ? table(t) : t) as string[][]), { version: "TEST Q3" });
  };

  it("FOOTNOTE_MARKS: City of Lucena (0431200000) loses its footnote mark and is placed in Quezon", () => {
    expect(FOOTNOTE_MARKS["0431200000"].mark).toBe("a/");
    expect(HUC_PROVINCE[hucKey("City of Lucena")]).toBe("Quezon");
    // Ang cell ng .xlsx: "City of Lucena" + superscript "a/"
    const cell = cellText({ richText: [{ text: "City of Lucena" }, { font: { vertAlign: "superscript" }, text: "a/" }] });
    expect(cell).toEqual({ text: "City of Lucenaa/", superscript: "a/" });
    // Italic na bahagi ng pangalan ay hindi mark: kasama sa pangalan
    expect(cellText({ richText: [{ text: "Rizal " }, { font: { italic: true }, text: "(Rural)" }] })).toBe("Rizal (Rural)");

    const lucena = ["0431200000,LUCENA_CELL,045624000,City,HUC", "0431200002,Barangay 1 ,045624002,Bgy,"];
    for (const fromXlsx of [true, false]) {
      const { index, provinceFiles, problems, applied } = build([...QUEZON, ...lucena], (t) =>
        t.map((r) => r.map((v) => (v === "LUCENA_CELL" ? (fromXlsx ? cell : "City of Lucenaa/") : v))));
      expect(problems).toEqual([]);
      const quezon = index.provinces.find((p) => p.code === "0405600000")!;
      expect(quezon.cities.map((c) => c.name)).toEqual(["Agdangan", "City of Lucena"]);
      expect(provinceFiles["0405600000"].cities["0431200000"]).toEqual([["0431200002", "Barangay 1"]]);
      expect(applied.join("\n")).toContain('FOOTNOTE_MARKS: 0431200000 "City of Lucenaa/" -> "City of Lucena"');
      expect(applied.join("\n")).toContain("City of Lucena -> Quezon (0405600000); correspondence code 0456 matches");
    }
  });

  it("stops on a mark it doesn't know (a superscript, a trailing a/ or a *)", () => {
    const sup = cellText({ richText: [{ text: "Agdangan" }, { font: { vertAlign: "superscript" }, text: "b/" }] });
    const r1 = build(QUEZON, (t) => t.map((r) => r.map((v) => (v === "Agdangan" ? sup : v))));
    expect(r1.problems.join(" ")).toContain('Unknown superscript "b/" in Agdanganb/ (0405601000)');
    const r2 = build(QUEZON.map((l) => l.replace("Binagbag", "Binagbagc/")));
    expect(r2.problems.join(" ")).toContain('Unexplained mark in the name "Binagbagc/" (0405601001)');
    const r3 = build(QUEZON.map((l) => l.replace("Binagbag", "Binagbag*")));
    expect(r3.problems.join(" ")).toContain('Unexplained mark in the name "Binagbag*" (0405601001)');
  });

  it("ASTERISK_MARKS: only the listed barangay loses its stray *", () => {
    expect(ASTERISK_MARKS["0603006029"]).toBe("Fuentes*");
    const iloilo = ["0603000000,Iloilo,063000000,Prov,", "0603006000,Barotac Nuevo,063006000,Mun,",
      "0603006029,Fuentes*,063006029,Bgy,"];
    const { provinceFiles, problems, applied } = build(iloilo);
    expect(problems).toEqual([]);
    expect(provinceFiles["0603000000"].cities["0603006000"]).toEqual([["0603006029", "Fuentes"]]);
    expect(applied).toContain('ASTERISK_MARKS: 0603006029 "Fuentes*" -> "Fuentes"');
    // Ang parehong pangalan sa ibang code ay hindi nalilinis
    expect(build(iloilo.map((l) => l.replace("0603006029,", "0603006030,"))).problems.join(" ")).toContain("Unexplained mark");
  });

  it("SPECIAL_GEOGRAPHIC_AREA: the BARMM area with no province becomes one selectable entry", () => {
    expect(SPECIAL_GEOGRAPHIC_AREA).toEqual({
      code: "1999900000", fileName: "Special Geographic Area", name: "Special Geographic Area (BARMM)",
    });
    // Sa file: walang Geographic Level ang hanay na 1999900000, at "Mun" ang 8 munisipyo
    const sga = [
      "1900000000,Bangsamoro Autonomous Region In Muslim Mindanao (BARMM),,Reg,",
      "1999900000,Special Geographic Area,,,",
      "1999901000,Kapalawan,,Mun,",
      "1999901001,Kib-Ayao,124702010,Bgy,",
      "1999908000,Tugunan,,Mun,",
      "1999908001,Barangay Demo,124702099,Bgy,",
    ];
    const { index, provinceFiles, problems, applied, regions } = build(sga);
    expect(problems).toEqual([]);
    expect(regions).toBe(1);
    expect(index.provinces).toEqual([{ code: "1999900000", name: "Special Geographic Area (BARMM)",
      cities: [{ code: "1999901000", name: "Kapalawan" }, { code: "1999908000", name: "Tugunan" }] }]);
    expect(provinceFiles["1999900000"].cities["1999901000"]).toEqual([["1999901001", "Kib-Ayao"]]);
    expect(applied).toContain('NO_LEVEL_ROWS: 1999900000 "Special Geographic Area" -> province "Special Geographic Area (BARMM)"');

    // Ibang pangalan sa parehong code, o ibang hanay na walang level: humihinto
    const renamed = build(sga.map((l) => l.replace("Special Geographic Area,", "Special Area,")));
    expect(renamed.problems.join(" ")).toContain("No geographic level for Special Area (1999900000)");
    expect(build([...sga, "1999800000,Another Area,,,"]).problems.join(" ")).toContain("No geographic level for Another Area (1999800000)");
  });

  it("NO_LEVEL_ROWS and HUC_CORR_EXCEPTIONS: Isabela's row is skipped and the city goes to Basilan, as Notes A.2 says", () => {
    const basilan = [
      "1900700000,Basilan,150700000,Prov,", "1900701000,Lamitan,150701000,City,CC", "1900701001,Uno,150701001,Bgy,",
      "0990100000,City of Isabela (Not a Province),099700000,,",
      "0990101000,City of Isabela,099701000,City,CC", "0990101002,Aguada,099701002,Bgy,",
    ];
    const { index, problems } = build(basilan);
    expect(problems).toEqual([]);
    expect(index.provinces.map((p) => p.name)).toEqual(["Basilan"]);
    expect(index.provinces[0].cities.map((c) => c.name)).toEqual(["City of Isabela", "Lamitan"]);
    expect(HUC_CORR_EXCEPTIONS["0990101000"]).toContain("Notes A.2");
    // Ibang HUC na hindi tugma ang correspondence code: humihinto
    const wrong = build([...QUEZON, "0431200000,City of Lucena,045924000,City,HUC", "0431200002,Barangay 1,045924002,Bgy,"]);
    expect(wrong.problems.join(" ")).toContain("HUC_PROVINCE puts City of Lucena (0431200000) in Quezon, but its correspondence code says 0459");
  });

  it("stops instead of guessing", () => {
    const unknownHuc = CSV + "\n0730600000,City of Nowhere,,City,HUC\n0730600001,Uno,,Bgy,";
    const { problems } = buildPsgc(rowsFromTable(parseCsv(unknownHuc)), { version: "T" });
    expect(problems.join(" ")).toContain("No province for City of Nowhere");
    const dup = CSV + "\n0102801001,Poblacion again,,Bgy,";
    expect(buildPsgc(rowsFromTable(parseCsv(dup)), { version: "T" }).problems.join(" ")).toContain("Duplicate code");
    expect(() => rowsFromTable([["a", "b"]])).toThrow(/header/);
  });
});

// Ang totoong listahan (wala pa hangga't hindi pinapatakbo ang converter sa PSA file)
const realIndex = import.meta.glob<IndexFile>(["../../public/psgc/index.json"], { import: "default", eager: true });
const realProvinces = import.meta.glob<ProvinceFile>(["../../public/psgc/*.json", "!../../public/psgc/index.json"],
  { import: "default", eager: true });
const index = Object.values(realIndex)[0];

describe.skipIf(!index)("Batch 29: the bundled PSGC list", () => {
  it("has the expected size, unique codes, and one file per province", () => {
    expect(index.version).toMatch(/PSGC/);
    expect(index.provinces.length).toBeGreaterThanOrEqual(80);
    const cityCount = index.provinces.reduce((n, p) => n + p.cities.length, 0);
    expect(cityCount).toBeGreaterThan(1500);
    const files = Object.values(realProvinces);
    expect(files.length).toBe(index.provinces.length);
    const codes = new Set<string>();
    let barangays = 0;
    for (const p of index.provinces) {
      expect(codes.has(p.code)).toBe(false);
      codes.add(p.code);
      const f = files.find((x) => x.province === p.code);
      expect(f, p.name).toBeTruthy();
      for (const c of p.cities) {
        expect(codes.has(c.code), c.name).toBe(false);
        codes.add(c.code);
        const list = f!.cities[c.code];
        expect(list?.length, c.name).toBeGreaterThan(0);
        for (const [code] of list) {
          expect(codes.has(code)).toBe(false);
          codes.add(code);
        }
        barangays += list.length;
      }
    }
    expect(barangays).toBeGreaterThan(40000);
  });

  it("places Urdaneta, Lucena and the Special Geographic Area as checked against the PSA file", () => {
    const where = (code: string) => index.provinces.find((p) => p.cities.some((c) => c.code === code));
    expect(where("0105546000")?.name).toBe("Pangasinan"); // City of Urdaneta
    expect(where("0431200000")?.name).toBe("Quezon"); // City of Lucena (footnote a/ removed)
    expect(index.provinces.flatMap((p) => p.cities).find((c) => c.code === "0431200000")?.name).toBe("City of Lucena");
    const sga = index.provinces.find((p) => p.code === "1999900000")!;
    expect(sga.name).toBe("Special Geographic Area (BARMM)");
    expect(sga.cities.map((c) => c.name).sort()).toEqual(
      ["Kadayangan", "Kapalawan", "Ligawasan", "Malidegao", "Nabalawag", "Old Kaabakan", "Pahamuddin", "Tugunan"]);
    const text = JSON.stringify(index) + JSON.stringify(Object.values(realProvinces));
    expect(text).not.toMatch(/[a-z]\/"|\*"/); // walang naiwang mark sa dulo ng pangalan
  });
});
