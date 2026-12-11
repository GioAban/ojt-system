/**
 * Batch 35: "Suggest nature" ng company import. Mungkahi lang (hindi ise-save hangga't hindi kinukumpirma), at
 * BLANGKO kapag may duda:
 * - Government: LGU, munisipyo, barangay, pulis, bumbero, COMELEC, DepEd, DTI at iba pang ahensya, at pampublikong paaralan.
 * - Business: mga company at tindahan.
 * - Industry: malinaw na manufacturing o planta lang.
 * - Blangko: kooperatiba, pribadong paaralan, simbahan/foundation, at kapag dalawang grupo ang tumugma.
 * - Hindi kailanman "Other".
 * Pangalan lang ng company ang tinitingnan (hindi ang address). Ang mungkahi ay ayon sa PANGALAN ng nature sa listahan
 * (company_natures); kapag wala ang pangalang iyon, walang mungkahi.
 */

export type NatureGroup = "Government" | "Business" | "Industry";

/** "Sta. Niña Elementary School" → " sta nina elementary school " */
export function words(name: string): string {
  const s = (name ?? "").normalize("NFD").replace(/\p{M}/gu, "").toLowerCase().replace(/[^a-z0-9]+/g, " ").trim();
  return ` ${s} `;
}

const has = (w: string, list: string[]) => list.some((p) => w.includes(` ${p} `));

/** Kooperatiba: laging blangko */
export const COOPERATIVE = ["cooperative", "coop", "co op", "multi purpose", "mpc"];

/** Simbahan, foundation at iba pang hindi tiyak: blangko */
export const UNSURE = ["foundation", "church", "parish", "diocese", "ministry", "ministries", "mission", "ngo"];

/** Paaralan (pampubliko man o pribado) */
export const SCHOOL = ["school", "college", "university", "academy", "institute", "montessori", "learning center",
  "learning centre", "seminary", "colegio", "escuela", "high school"];
/** Pampublikong paaralan */
export const PUBLIC_SCHOOL = ["national high school", "elementary school", "central school", "integrated school",
  "national school", "state university", "state college", "schools division", "division office", "senior high school",
  "national science high school", "polytechnic state"];
/** Palatandaan ng pribadong paaralan (mas malakas kaysa sa PUBLIC_SCHOOL) */
export const PRIVATE_SCHOOL = ["academy", "montessori", "learning center", "learning centre", "christian", "catholic",
  "saint", "st", "international", "foundation", "inc", "incorporated", "corp", "corporation", "college of", "colegio",
  "seminary", "baptist", "adventist", "methodist", "islamic", "madrasah"];

export const GOVERNMENT = ["lgu", "municipal", "municipality", "city hall", "capitol", "provincial", "province of",
  "city of", "municipality of", "barangay", "brgy", "sangguniang", "office of the", "department of", "bureau",
  "commission", "regional office", "district office", "government", "authority", "police", "pnp", "fire", "bfp", "bjmp",
  "comelec", "deped", "dti", "doh", "dole", "dpwh", "dswd", "denr", "bir", "sss", "gsis", "philhealth", "pag ibig",
  "hdmf", "lto", "ltfrb", "psa", "nbi", "ched", "tesda", "neda", "nia", "nfa", "nha", "prc", "csc", "coa", "dost",
  "dict", "dar", "doj", "dof", "dbm", "dot", "dilg", "mpdo", "mswdo", "cswdo", "mdrrmo", "cdrrmo", "pdrrmo", "peso",
  "rhu", "rural health unit", "health office", "trial court", "court of", "hall of justice", "register of deeds", "treasurer",
  "assessor", "water district", "post office", "phlpost", "philpost", "national library", "provincial hospital",
  "district hospital"];

/** Malinaw na manufacturing o planta lang */
export const INDUSTRY = ["manufacturing", "manufacturer", "manufacturers", "factory", "plant", "mill", "mills",
  "refinery", "foundry", "fabrication", "power plant", "processing plant"];

/** Company at tindahan */
export const BUSINESS = ["enterprises", "enterprise", "trading", "store", "shop", "mart", "supermarket", "grocery",
  "bakeshop", "bakery", "restaurant", "cafe", "eatery", "canteen", "hotel", "resort", "inn", "pharmacy", "drugstore",
  "hardware", "merchandise", "marketing", "services", "solutions", "consultancy", "consulting", "salon", "boutique",
  "lending", "pawnshop", "printing", "travel and tours", "travels", "computer center", "internet cafe", "gasoline",
  "appliance", "appliances", "furniture", "auto supply", "motors", "dealer", "distributor", "distribution", "outlet",
  "bpo", "call center", "realty"];

/** Mahinang palatandaan ng company: ginagamit lang kapag walang ibang tumugma */
export const COMPANY_SUFFIX = ["inc", "incorporated", "corp", "corporation", "co", "company", "ltd", "opc"];

export function suggestGroup(name: string): NatureGroup | null {
  const w = words(name);
  if (w.trim() === "") return null;
  if (has(w, COOPERATIVE)) return null;
  if (has(w, SCHOOL)) {
    if (has(w, PUBLIC_SCHOOL) && !has(w, PRIVATE_SCHOOL)) return "Government";
    return null;
  }
  if (has(w, UNSURE)) return null;
  const groups = new Set<NatureGroup>();
  if (has(w, GOVERNMENT)) groups.add("Government");
  if (has(w, INDUSTRY)) groups.add("Industry");
  if (has(w, BUSINESS)) groups.add("Business");
  if (groups.size === 1) return [...groups][0];
  if (groups.size > 1) return null;
  if (has(w, COMPANY_SUFFIX)) return "Business";
  return null;
}

/** Ang id ng nature na may ganitong pangalan (hindi Other), o null */
export function suggestNatureId(name: string, natures: { id: number; name: string }[]): number | null {
  const g = suggestGroup(name);
  if (!g) return null;
  const n = natures.find((x) => x.name.trim().toLowerCase() === g.toLowerCase());
  return n ? n.id : null;
}
