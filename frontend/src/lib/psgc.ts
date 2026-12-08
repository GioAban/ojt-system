/**
 * Batch 29: ang listahan ng province, city / municipality at barangay (PSGC ng Philippine Statistics Authority).
 * Kasama sa app sa public/psgc/ (gawa ng scripts/psgc-build.mjs), hindi sa main bundle at hindi sa precache ng
 * service worker: kinukuha lang kapag binuksan ang address form.
 * - index.json: lahat ng province at ang kanilang city / municipality
 * - <provinceCode>.json: ang mga barangay ng isang province, ayon sa city
 */
import { cityDisplay } from "@/lib/address";
import type { ComboboxOption } from "@/components/ui/combobox";

export interface PsgcCity { code: string; name: string }
export interface PsgcProvince { code: string; name: string; cities: PsgcCity[] }
export interface PsgcIndex { version: string; source: string; provinces: PsgcProvince[] }
/** [code, name] */
export type PsgcBarangay = [string, string];
export interface PsgcProvinceFile { version: string; province: string; cities: Record<string, PsgcBarangay[]> }

const base = `${import.meta.env.BASE_URL ?? "/"}psgc/`.replace(/\/{2,}/g, "/");

let indexPromise: Promise<PsgcIndex> | null = null;
const provincePromises = new Map<string, Promise<PsgcProvinceFile>>();

async function getJson<T>(url: string): Promise<T> {
  const res = await fetch(url, { cache: "default" });
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  return (await res.json()) as T;
}

/** Ang index (isang beses lang kinukuha; inuulit kapag nabigo) */
export function loadPsgcIndex(): Promise<PsgcIndex> {
  if (!indexPromise) {
    indexPromise = getJson<PsgcIndex>(`${base}index.json`).catch((e) => {
      indexPromise = null;
      throw e;
    });
  }
  return indexPromise;
}

/** Ang mga barangay ng isang province (kinukuha kapag napili ang province) */
export function loadPsgcProvince(code: string): Promise<PsgcProvinceFile> {
  if (!/^\d{1,10}$/.test(code)) return Promise.reject(new Error("Invalid province code"));
  let p = provincePromises.get(code);
  if (!p) {
    p = getJson<PsgcProvinceFile>(`${base}${code}.json`).catch((e) => {
      provincePromises.delete(code);
      throw e;
    });
    provincePromises.set(code, p);
  }
  return p;
}

/** Para sa mga test */
export function resetPsgcCache() {
  indexPromise = null;
  provincePromises.clear();
}

/** Ayon sa alpabeto (walang pakialam sa malaki o maliit na titik at sa tuldik) */
const byLabel = (a: ComboboxOption, b: ComboboxOption) => a.label.localeCompare(b.label, "en", { sensitivity: "base" });

export function provinceOptions(index: PsgcIndex | null): ComboboxOption[] {
  if (!index) return [];
  return index.provinces.map((p) => ({ value: p.code, label: p.name })).sort(byLabel);
}

/**
 * Ang city ay ipinapakita bilang "Urdaneta City" (Q4); hinahanap din ang opisyal na "City of Urdaneta".
 */
export function cityOptions(index: PsgcIndex | null, provinceCode: string | null): ComboboxOption[] {
  const p = index?.provinces.find((x) => x.code === provinceCode);
  if (!p) return [];
  return p.cities.map((c) => {
    const label = cityDisplay(c.name);
    return { value: c.code, label, keywords: label === c.name ? undefined : c.name };
  }).sort(byLabel);
}

/** Ang value ng huling option: "My barangay isn't listed" */
export const BARANGAY_NOT_LISTED = "__not_listed__";
export const BARANGAY_NOT_LISTED_LABEL = "My barangay isn't listed";

export function barangayOptions(file: PsgcProvinceFile | null, cityCode: string | null): ComboboxOption[] {
  const list = cityCode && file ? file.cities[cityCode] ?? [] : [];
  const opts: ComboboxOption[] = list.map(([code, name]) => ({ value: code, label: name })).sort(byLabel);
  // Laging huli, kahit ano ang hinahanap, para may madaanan kapag wala sa listahan
  opts.push({ value: BARANGAY_NOT_LISTED, label: BARANGAY_NOT_LISTED_LABEL, sticky: true });
  return opts;
}

/** "Source: PSA, PSGC 2026 Q3" */
export function sourceLine(index: PsgcIndex | null): string {
  if (!index) return "Source: Philippine Statistics Authority (PSGC)";
  return `Source: Philippine Statistics Authority, ${index.version || "PSGC"}`;
}
