// Batch 29: ang paggawa ng listahan ng lugar mula sa PSGC ng Philippine Statistics Authority (PSA).
// Puro (walang file): ginagamit ng psgc-build.mjs at ng mga test (src/lib/psgc.test.ts).
//
// Ang 10-digit na PSGC code ay RR PPP MM BBB: region, province, city / municipality, barangay.
// - Ang highly urbanized city (HUC) ay may sariling "province" na code; inilalagay ito sa province na kinalalagyan
//   (HUC_PROVINCE sa ibaba, hal. Baguio → Benguet). Ang hindi nakalista ay nagpapahinto sa build (walang hula).
// - Ang NCR ay ipinapakita bilang province na "Metro Manila".
// - Ang barangay ng Manila ay nasa ilalim ng sub-municipality (Tondo I/II, …) at ibinabalik sa City of Manila.

export const METRO_MANILA = { code: "1300000000", name: "Metro Manila" };

/**
 * Mga HUC (at iba pang lungsod na may sariling code) sa labas ng NCR at ang province na kinalalagyan nila.
 * Key: ang pangalan sa PSGC na maliliit na titik, walang "city of" at walang nasa panaklong.
 */
export const HUC_PROVINCE = {
  "baguio": "Benguet",
  "angeles": "Pampanga",
  "olongapo": "Zambales",
  "lucena": "Quezon",
  "puerto princesa": "Palawan",
  "iloilo": "Iloilo",
  "bacolod": "Negros Occidental",
  "cebu": "Cebu",
  "lapu-lapu": "Cebu",
  "mandaue": "Cebu",
  "tacloban": "Leyte",
  "ormoc": "Leyte",
  "zamboanga": "Zamboanga del Sur",
  "iligan": "Lanao del Norte",
  "cagayan de oro": "Misamis Oriental",
  "davao": "Davao del Sur",
  "general santos": "South Cotabato",
  "butuan": "Agusan del Norte",
  "isabela": "Basilan",
  "cotabato": "Maguindanao del Norte",
  "santiago": "Isabela",
  "dagupan": "Pangasinan",
  "naga": "Camarines Sur",
};

/** "City of Lapu-Lapu (Opon)" → "lapu-lapu"; "Cotabato City" → "cotabato" */
export function hucKey(name) {
  return String(name ?? "")
    .replace(/\(.*?\)/g, " ")
    .replace(/^\s*city\s+of\s+/i, "")
    .replace(/\s+city\s*$/i, "")
    .replace(/\s+/g, " ")
    .trim()
    .toLowerCase();
}

const LEVELS = {
  reg: "region", prov: "province", dist: "district", sga: "province",
  city: "city", mun: "municipality", submun: "submunicipality", bgy: "barangay",
};

/** Ang antas ayon sa "Geographic Level" ng PSA (Reg, Prov, Dist, City, Mun, SubMun, Bgy, SGA) */
export function levelOf(raw) {
  const k = String(raw ?? "").trim().toLowerCase().replace(/[^a-z]/g, "");
  return LEVELS[k] ?? null;
}

/** Ang code bilang 10 digit (ang Excel ay puwedeng magbigay ng number na walang 0 sa unahan) */
export function code10(raw) {
  const s = String(raw ?? "").trim().replace(/\.0+$/, "");
  if (!/^\d{9,10}$/.test(s)) return null;
  return s.padStart(10, "0");
}

const clean = (v) => String(v ?? "").replace(/ /g, " ").replace(/\s+/g, " ").trim();

/**
 * Mga TALANG NAKADIKIT SA PANGALAN (footnote mark). Sa .xlsx ng PSA, ang mark ay superscript na bahagi ng cell; sa
 * .csv ay nakadikit na ito sa dulo ng pangalan. Tinatanggal lang ang eksaktong mark ng eksaktong code na nakalista.
 * Ang ibang superscript, o pangalang nagtatapos sa "/", ay nagpapahinto sa build.
 */
export const FOOTNOTE_MARKS = {
  // 0431200000 City of Lucena: ang "a/" ay ang footnote sa dulo ng PSGC sheet (= Notes A.4): "As noted by the PSA
  // Board, Lucena City is treated as an HUC for statistical purposes…". Hindi bahagi ng pangalan.
  "0431200000": { mark: "a/", reason: "footnote a/ (Notes A.4: Lucena treated as an HUC for statistical purposes)" },
};

/**
 * Mga BARANGAY NA MAY "*" SA DULO. Hindi ipinapaliwanag ng Notes ng PSA ang "*" sa pangalan ng barangay (ang "*" sa
 * Notes ay para sa Income Classification ng mga LGU), kaya itinuturing itong mark, hindi bahagi ng pangalan.
 * Nakalista isa-isa; ang bagong pangalang may "*" ay nagpapahinto sa build.
 */
export const ASTERISK_MARKS = {
  "0603006029": "Fuentes*", // Region VI, PSGC 2026 Q3
  "0907227014": "Tugop*", // Region IX, PSGC 2026 Q3
  "1907004015": "Bagid*", // BARMM, PSGC 2026 Q3
};

/**
 * Mga hanay na WALANG "Geographic Level" sa file. Bawat isa ay nakalista; ang hindi nakalista ay nagpapahinto sa build.
 * - 0990100000 "City of Isabela (Not a Province)": hindi province (Notes A.2); ang City of Isabela mismo ay may sariling
 *   hanay na City at inilalagay sa Basilan (HUC_PROVINCE). Nilalaktawan.
 * - 1999900000 "Special Geographic Area": ang grupo ng 8 munisipyo ng BARMM na walang province (Kapalawan, Old
 *   Kaabakan, Kadayangan, Nabalawag, Pahamuddin, Malidegao, Ligawasan, Tugunan). Ang file mismo ang naglagay sa kanila
 *   sa code na ito (antas ng province), kaya ito ang "province" nila sa app, may "(BARMM)" para malinaw.
 */
export const SPECIAL_GEOGRAPHIC_AREA = {
  code: "1999900000", fileName: "Special Geographic Area", name: "Special Geographic Area (BARMM)",
};
export const NO_LEVEL_ROWS = {
  "0990100000": { fileName: "City of Isabela (Not a Province)", use: "skip" },
  [SPECIAL_GEOGRAPHIC_AREA.code]: { fileName: SPECIAL_GEOGRAPHIC_AREA.fileName, use: "province" },
};

/** Ang pangalan na wala na ang nakalistang mark; ang hindi maipaliwanag na mark ay idinadagdag sa problems */
export function cleanName(code, rawName, superscript, problems, applied = []) {
  let name = clean(rawName);
  const foot = FOOTNOTE_MARKS[code];
  if (superscript && (!foot || clean(superscript) !== foot.mark)) {
    problems.push(`Unknown superscript "${clean(superscript)}" in ${name} (${code}). Add it to FOOTNOTE_MARKS if it is a footnote.`);
  }
  if (foot && name.endsWith(foot.mark)) {
    name = name.slice(0, -foot.mark.length).trim();
    applied.push(`FOOTNOTE_MARKS: ${code} "${name}${foot.mark}" -> "${name}" (${foot.reason})`);
  }
  if (ASTERISK_MARKS[code] && name === ASTERISK_MARKS[code]) {
    name = name.slice(0, -1).trim();
    applied.push(`ASTERISK_MARKS: ${code} "${ASTERISK_MARKS[code]}" -> "${name}"`);
  }
  if (name.endsWith("/") || name.includes("*")) {
    problems.push(`Unexplained mark in the name "${name}" (${code}). Add it to FOOTNOTE_MARKS or ASTERISK_MARKS after checking the PSA notes.`);
  }
  return name;
}

/**
 * Mga lungsod sa HUC_PROVINCE na HINDI tugma ang correspondence code sa province (sadya, ayon sa PSA). Kung wala rito,
 * ang hindi pagtutugma ay nagpapahinto sa build.
 */
export const HUC_CORR_EXCEPTIONS = {
  // 0990101000 City of Isabela: nasa isla ng Basilan, pero bahagi ng Region IX at may sariling province code
  // (Notes A.2 ng PSGC file; correspondence code 0997…, ang Basilan ay 1507…)
  "0990101000": "Notes A.2: geographically in Basilan, administratively Region IX with a special province code",
};

/** Ang unang 4 digit ng 9-digit na correspondence code (RR PP: ang lumang region at province) */
function corrProvince(raw) {
  const s = String(raw ?? "").trim().replace(/\.0+$/, "");
  return /^\d{8,9}$/.test(s) ? s.padStart(9, "0").slice(0, 4) : null;
}

/**
 * @param rows   [{ code, name, level, corr?, superscript? }] (raw mula sa file)
 * @param meta   { version, source }
 * @returns {{ index, provinceFiles, backend, problems }}
 *   index:         { version, source, provinces: [{ code, name, cities: [{ code, name }] }] }
 *   provinceFiles: { [provinceCode]: { version, province, cities: { [cityCode]: [[code, name]] } } }
 *   backend:       { version, source, provinces: [{ code, name, cities: [{ code, name, barangays: [[code, name]] }] }] }
 *   problems:      mga mensahe (walang laman = maayos)
 */
export function buildPsgc(rows, meta) {
  const problems = [];
  const applied = []; // ang mga tuntuning ginamit (ipinapakita ng psgc-build.mjs)
  let regions = 0;
  const provinces = new Map(); // code → { code, name, cities: Map }
  const byProvinceName = new Map();
  const cities = new Map(); // code → { code, name, provinceCode, barangays: [] }
  const submuns = new Map(); // code → cityCode
  const pendingCities = [];
  const pendingBarangays = [];
  const pendingSubmuns = [];
  const seen = new Set();

  for (const r of rows) {
    const code = code10(r.code);
    if (!code) continue; // header, mga talang walang code (hal. ang footnote sa dulo ng sheet)
    const name = cleanName(code, r.name, r.superscript, problems, applied);
    let level = levelOf(r.level);
    if (!level) {
      const known = NO_LEVEL_ROWS[code];
      if (!known || known.fileName !== name) {
        problems.push(`No geographic level for ${name} (${code}). Add it to NO_LEVEL_ROWS in scripts/psgc-core.mjs after checking the PSA notes.`);
        continue;
      }
      applied.push(`NO_LEVEL_ROWS: ${code} "${name}" -> ${known.use === "skip" ? "skipped" : `province "${SPECIAL_GEOGRAPHIC_AREA.name}"`}`);
      if (known.use === "skip") continue;
      level = known.use;
    }
    if (!name) continue;
    if (seen.has(code)) { problems.push(`Duplicate code ${code} (${name}).`); continue; }
    seen.add(code);
    if (level === "region") regions++;
    if (level === "province") {
      const shown = code === SPECIAL_GEOGRAPHIC_AREA.code ? SPECIAL_GEOGRAPHIC_AREA.name : name;
      const p = { code, name: shown, corr: corrProvince(r.corr), cities: new Map() };
      provinces.set(code, p);
      byProvinceName.set(name.toLowerCase(), p);
    } else if (level === "city" || level === "municipality") {
      pendingCities.push({ code, name, corr: corrProvince(r.corr) });
    } else if (level === "submunicipality") {
      pendingSubmuns.push({ code, name });
    } else if (level === "barangay") {
      pendingBarangays.push({ code, name });
    }
  }

  const ncr = { code: METRO_MANILA.code, name: METRO_MANILA.name, cities: new Map() };

  for (const c of pendingCities) {
    const provCode = c.code.slice(0, 5) + "00000";
    let p = provinces.get(provCode);
    if (!p && c.code.startsWith("13")) p = ncr;
    if (!p) {
      const target = HUC_PROVINCE[hucKey(c.name)];
      p = target ? byProvinceName.get(target.toLowerCase()) : undefined;
      if (p) applied.push(`HUC_PROVINCE: ${c.code} ${c.name} -> ${p.name} (${p.code})`
        + (HUC_CORR_EXCEPTIONS[c.code] ? `; HUC_CORR_EXCEPTIONS: ${HUC_CORR_EXCEPTIONS[c.code]}` : `; correspondence code ${c.corr ?? "-"} matches`));
      if (!p) {
        problems.push(`No province for ${c.name} (${c.code}). Add it to HUC_PROVINCE in scripts/psgc-core.mjs.`);
        continue;
      }
      // Pagsusuri sa file mismo: ang correspondence code ng lungsod ay dapat nasa ilalim ng province na iyon
      if (c.corr && p.corr && c.corr !== p.corr && !HUC_CORR_EXCEPTIONS[c.code]) {
        problems.push(`HUC_PROVINCE puts ${c.name} (${c.code}) in ${p.name}, but its correspondence code says ${c.corr}xxxxx, not ${p.corr}xxxxx.`);
        continue;
      }
    }
    const city = { code: c.code, name: c.name, provinceCode: p.code, barangays: [] };
    cities.set(c.code, city);
    p.cities.set(c.code, city);
  }
  if (ncr.cities.size > 0) provinces.set(ncr.code, ncr);

  // Sub-municipality (hal. Tondo I/II ng Manila): ang city na may parehong unang 5 digit
  for (const s of pendingSubmuns) {
    const city = [...cities.values()].find((c) => c.code.slice(0, 5) === s.code.slice(0, 5) && c.code.slice(5, 7) === "00");
    if (city) submuns.set(s.code, city.code);
    else problems.push(`No city for the sub-municipality ${s.name} (${s.code}).`);
  }

  for (const b of pendingBarangays) {
    const parent = b.code.slice(0, 7) + "000";
    const cityCode = cities.has(parent) ? parent : submuns.get(parent);
    const city = cityCode ? cities.get(cityCode) : undefined;
    if (!city) { problems.push(`No city for the barangay ${b.name} (${b.code}).`); continue; }
    city.barangays.push([b.code, b.name]);
  }

  for (const p of provinces.values()) {
    if (p.cities.size === 0) problems.push(`The province ${p.name} (${p.code}) has no cities.`);
  }
  for (const c of cities.values()) {
    if (c.barangays.length === 0) problems.push(`${c.name} (${c.code}) has no barangays.`);
  }

  const byName = (a, b) => a.name.localeCompare(b.name, "en", { sensitivity: "base" }) || a.code.localeCompare(b.code);
  const provList = [...provinces.values()].sort(byName);
  const version = clean(meta?.version);
  const source = clean(meta?.source) || "Philippine Statistics Authority, Philippine Standard Geographic Code (PSGC)";

  const index = {
    version, source,
    provinces: provList.map((p) => ({
      code: p.code, name: p.name,
      cities: [...p.cities.values()].sort(byName).map((c) => ({ code: c.code, name: c.name })),
    })),
  };
  const provinceFiles = {};
  for (const p of provList) {
    const out = {};
    for (const c of [...p.cities.values()].sort(byName)) {
      out[c.code] = [...c.barangays].sort((a, b) => a[1].localeCompare(b[1], "en", { sensitivity: "base" }) || a[0].localeCompare(b[0]));
    }
    provinceFiles[p.code] = { version, province: p.code, cities: out };
  }
  const backend = {
    version, source,
    provinces: provList.map((p) => ({
      code: p.code, name: p.name,
      cities: [...p.cities.values()].sort(byName).map((c) => ({
        code: c.code, name: c.name, barangays: provinceFiles[p.code].cities[c.code],
      })),
    })),
  };
  return { index, provinceFiles, backend, problems, applied, regions };
}

/**
 * Ang laman ng isang cell ng ExcelJS bilang teksto. Ang rich text ay pinagdudugtong; ang superscript na bahagi
 * (footnote mark ng PSA) ay hiwalay na ibinabalik para suriin ng cleanName: { text, superscript }.
 */
export function cellText(v) {
  if (v == null) return "";
  if (typeof v !== "object") return String(v);
  if ("richText" in v) {
    const normal = v.richText.filter((t) => t.font?.vertAlign !== "superscript").map((t) => t.text).join("");
    const sup = v.richText.filter((t) => t.font?.vertAlign === "superscript").map((t) => t.text).join("");
    // Sa text ay naiiwan ang mark sa dulo (gaya ng sa .csv), para iisang tuntunin ang nag-aalis
    return sup ? { text: normal + sup, superscript: sup } : normal;
  }
  if ("result" in v) return String(v.result ?? "");
  if ("text" in v) return String(v.text ?? "");
  return String(v);
}

/** Simpleng CSV (RFC 4180: may panipi, kuwit at bagong linya sa loob ng panipi) */
export function parseCsv(text) {
  const rows = [];
  let row = [];
  let field = "";
  let quoted = false;
  const s = text.replace(/^﻿/, "");
  for (let i = 0; i < s.length; i++) {
    const ch = s[i];
    if (quoted) {
      if (ch === '"') {
        if (s[i + 1] === '"') { field += '"'; i++; } else quoted = false;
      } else field += ch;
    } else if (ch === '"') quoted = true;
    else if (ch === ",") { row.push(field); field = ""; }
    else if (ch === "\n" || ch === "\r") {
      if (ch === "\r" && s[i + 1] === "\n") i++;
      row.push(field); field = "";
      if (row.some((v) => v !== "")) rows.push(row);
      row = [];
    } else field += ch;
  }
  row.push(field);
  if (row.some((v) => v !== "")) rows.push(row);
  return rows;
}

/**
 * Hinahanap ang header (ang unang hanay na may "PSGC", "Name" at "Geographic Level") at ibinabalik ang mga hanay.
 * @param table mga hanay ng cell (string)
 */
export function rowsFromTable(table) {
  for (let h = 0; h < Math.min(table.length, 20); h++) {
    const head = table[h].map((v) => clean(v).toLowerCase());
    const codeCol = head.findIndex((v) => v.includes("psgc"));
    const nameCol = head.findIndex((v) => v === "name");
    const levelCol = head.findIndex((v) => v.includes("geographic level"));
    const corrCol = head.findIndex((v) => v.includes("correspondence"));
    if (codeCol < 0 || nameCol < 0 || levelCol < 0) continue;
    return table.slice(h + 1).map((r) => {
      const n = r[nameCol];
      return {
        code: r[codeCol], level: r[levelCol], corr: corrCol >= 0 ? r[corrCol] : undefined,
        // Ang cell ng .xlsx na may superscript ay { text, superscript } (tingnan ang cellText)
        name: n && typeof n === "object" ? n.text : n,
        superscript: n && typeof n === "object" ? n.superscript : undefined,
      };
    });
  }
  throw new Error('Couldn\'t find the header row. Expected columns "10-digit PSGC", "Name" and "Geographic Level".');
}
