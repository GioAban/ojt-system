/**
 * Batch 35: "Fix capitalisation" ng company import (opsyonal, may preview at Undo). Binabago lang ang cell na puro
 * MALAKI o puro maliit na titik; ang may halo (hal. "DepEd Pangasinan") ay iniiwan. Hindi itinatama ang baybay.
 * - Nananatiling MALAKI: mga kilalang acronym (SSS, COMELEC, DTI, LGU…), Roman numeral (II–XII), at salitang walang
 *   patinig (hal. "BLDG" kapag hindi kilalang daglat).
 * - May sariling anyo: DepEd, PhilHealth, Pag-IBIG.
 * - Maliit sa gitna: of, and, the, ng, sa, at, for, in, on, by, to.
 */

export const KEEP_UPPER = new Set(["SSS", "GSIS", "COMELEC", "DTI", "LGU", "DOH", "DILG", "DOLE", "DPWH", "DSWD", "DENR",
  "BIR", "PNP", "BFP", "BJMP", "LTO", "LTFRB", "PSA", "NBI", "CHED", "TESDA", "NEDA", "PCSO", "PAGCOR", "NIA", "NFA",
  "NHA", "PRC", "CSC", "COA", "DOST", "DICT", "DOT", "DAR", "DA", "DOJ", "DOF", "DBM", "MPDO", "MSWDO", "CSWDO", "MDRRMO",
  "CDRRMO", "PDRRMO", "PESO", "BPLO", "OIC", "HR", "HRMO", "IT", "ICT", "BPO", "PLDT", "BDO", "BPI", "PNB", "LBP", "DBP",
  "RCBC", "ATM", "CPA", "MD", "RN", "RHU", "MMDA", "OWWA", "POEA", "DMW", "HDMF", "IBIG", "OPC", "LGBTQ", "NGO", "PTA",
  "SB", "SP", "BSP", "PPA", "NAPOLCOM", "CAAP", "MIAA", "NCR", "ARMM", "BARMM", "USA", "UK", "TV", "FM",
  "PH", "USB", "SM", "ABS", "CBN", "GMA"]);

const SPECIAL: Record<string, string> = { DEPED: "DepEd", PHILHEALTH: "PhilHealth", PHILPOST: "PhilPost", PHLPOST: "PHLPost" };

/** Daglat na may tuldok na Title case: St., Sto., Sta., Brgy., Engr.… */
const TITLE_ABBR = new Set(["ST", "STO", "STA", "BRGY", "BLDG", "MR", "MRS", "MS", "DR", "ENGR", "ATTY", "HON", "JR",
  "SR", "SGT", "GEN", "COL", "CAPT", "PROF", "REV", "FR", "SIS", "CORP", "INC", "CO", "NO", "BLK", "LT", "PUROK", "KM", "LTD"]);

const ROMAN = new Set(["II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII"]);
const SMALL = new Set(["of", "and", "the", "ng", "sa", "at", "for", "in", "on", "by", "to"]);

const letters = (s: string) => s.replace(/[^\p{L}]/gu, "");

/** Puro malaki o puro maliit (may kahit isang titik) */
export function isOneCase(s: string): boolean {
  const l = letters(s);
  if (!l) return false;
  return l === l.toUpperCase() || l === l.toLowerCase();
}

function title(core: string): string {
  const lower = core.toLowerCase();
  // "o'brien" → "O'brien"; ang "'s" ay nananatiling maliit
  return lower.charAt(0).toUpperCase() + lower.slice(1);
}

/** Isang bahagi (walang espasyo o gitling) */
function part(p: string, first: boolean): string {
  const m = /^([^\p{L}\p{N}]*)([\p{L}\p{N}'’.]*?)([^\p{L}\p{N}]*)$/u.exec(p);
  if (!m) return p;
  const [, pre, coreRaw, post] = m;
  const core = coreRaw.replace(/\.$/, "");
  const dot = coreRaw.endsWith(".") ? "." : "";
  if (!core) return p;
  const up = letters(core).toUpperCase().normalize("NFD").replace(/\p{M}/gu, "");
  let out: string;
  if (SPECIAL[up]) out = SPECIAL[up];
  else if (/\d/.test(core)) out = core;
  else if (KEEP_UPPER.has(up)) out = core.toUpperCase();
  else if (TITLE_ABBR.has(up)) out = title(core);
  else if (ROMAN.has(up)) out = core.toUpperCase();
  else if (!first && SMALL.has(core.toLowerCase())) out = core.toLowerCase();
  else if (core.includes(".") && /^(\p{L}\.)+\p{L}?$/u.test(core + dot)) out = core.toUpperCase(); // "A.B.C." initials
  else if (!/[aeiouyAEIOUY]/.test(up) && up.length >= 2) out = core.toUpperCase();
  else out = title(core);
  return pre + out + dot + post;
}

/** Inaayos ang malaki/maliit na titik; hindi ginagalaw kapag may halo na */
export function fixCase(s: string): string {
  if (!isOneCase(s)) return s;
  let first = true;
  return s.split(/(\s+)/).map((token) => {
    if (/^\s+$/.test(token)) return token;
    const out = token.split("-").map((p, i) => part(p, first && i === 0)).join("-");
    if (letters(token)) first = false;
    return out;
  }).join("");
}
