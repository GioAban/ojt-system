/**
 * Batch 29: ang pormal na anyo ng address, hal. "123 Rizal St., Brgy. Poblacion, Urdaneta City, Pangasinan 2428".
 * Kapareho ng service/AddressFormat.java; iisang listahan ng kaso ang sinusubok ng dalawa
 * (backend/src/test/resources/batch29/address-format-cases.json).
 * - Trim at iisang espasyo lang; walang dobleng kuwit; nilalaktawan ang walang laman.
 * - "Brgy." sa unahan ng barangay ("Barangay 123", "Bgy. X" at "Brgy X" ay nagiging "Brgy. 123", "Brgy. X").
 * - "City of X" ay "X City" (maliban kung nagtatapos na sa "City").
 * - Hindi binabago ang malaki o maliit na titik.
 */

/** Ang naka-save na bahagi-bahaging address (AddressRules.View); null sa server = lumang tinype na address */
export interface AddressView {
  street: string | null;
  provinceCode: string;
  province: string;
  cityCode: string;
  city: string;
  /** null kapag tinype ("My barangay isn't listed") */
  barangayCode: string | null;
  barangay: string;
  zip: string | null;
}

/** Ang ipinapadala sa server (AddressRules.Input): mga code lang; ang mga pangalan ay kinukuha ng server sa listahan */
export interface AddressInput {
  street: string;
  provinceCode: string;
  cityCode: string;
  /** null kapag tinype ang barangay */
  barangayCode: string | null;
  /** ang tinype na barangay (kapag barangayCode = null) */
  barangay: string;
  zip: string;
}

/** Ang laman ng form: mga code at pangalan (para maipakita ang buong address bago i-save) */
export interface AddressDraft {
  street: string;
  provinceCode: string | null;
  province: string;
  cityCode: string | null;
  city: string;
  /** null kapag wala pang napili o tinype ang barangay */
  barangayCode: string | null;
  barangay: string;
  /** true = "My barangay isn't listed" (tinype ang barangay) */
  barangayTyped: boolean;
  zip: string;
}

export const EMPTY_ADDRESS: AddressDraft = {
  street: "", provinceCode: null, province: "", cityCode: null, city: "",
  barangayCode: null, barangay: "", barangayTyped: false, zip: "",
};

export const STREET_MAX = 150;
export const BARANGAY_MAX = 120;
export const ADDRESS_MAX = 255;

/** Ang mensahe ng server kapag hindi pa naidadagdag ang listahan (AddressRules) */
export const LIST_UNAVAILABLE = "The list of places isn't available right now. Please try again later.";

/** Trim, iisang espasyo, walang kuwit sa unahan o hulihan, at walang paulit-ulit na kuwit */
export function cleanAddress(v: string | null | undefined): string {
  if (v == null) return "";
  let s = v.replace(/\u00a0/g, " ").replace(/\s+/g, " ").trim();
  s = s.replace(/\s*,(\s*,)+/g, ",").replace(/\s*,\s*/g, ", ");
  s = s.replace(/^[,\s]+/, "").replace(/[,\s]+$/, "");
  return s;
}

/** "City of Urdaneta" → "Urdaneta City"; "Quezon City" at mga munisipyo ay ganoon pa rin */
export function cityDisplay(official: string | null | undefined): string {
  const s = cleanAddress(official);
  const m = /^city\s+of\s+(.+)$/i.exec(s);
  if (!m) return s;
  const rest = m[1].trim();
  return rest.toLowerCase().endsWith("city") ? rest : `${rest} City`;
}

/** "Poblacion" → "Brgy. Poblacion"; "Barangay 123" → "Brgy. 123" */
export function barangayDisplay(name: string | null | undefined): string {
  const s = cleanAddress(name);
  if (!s) return "";
  const m = /^(?:barangay|brgy|bgy)\.?\s+(.+)$/i.exec(s);
  return `Brgy. ${m ? m[1].trim() : s}`;
}

export function formatAddress(
  street: string | null | undefined,
  barangay: string | null | undefined,
  city: string | null | undefined,
  province: string | null | undefined,
  zip: string | null | undefined,
): string {
  const parts = [cleanAddress(street), barangayDisplay(barangay), cityDisplay(city), cleanAddress(province)]
    .filter((p) => p !== "");
  const z = cleanAddress(zip);
  const out = parts.join(", ");
  if (!z) return out;
  return out ? `${out} ${z}` : z;
}

export function formatDraft(d: AddressDraft): string {
  return formatAddress(d.street, d.barangay, d.city, d.province, d.zip);
}

/** "City, Province" (ang location ng company) */
export function locationOf(city: string | null | undefined, province: string | null | undefined): string {
  const c = cityDisplay(city);
  const p = cleanAddress(province);
  return !c ? p : !p ? c : `${c}, ${p}`;
}

/** Ang naka-save na bahagi bilang laman ng form (pang-edit) */
export function draftOf(v: AddressView | null | undefined): AddressDraft {
  if (!v) return { ...EMPTY_ADDRESS };
  return {
    street: v.street ?? "",
    provinceCode: v.provinceCode, province: v.province,
    cityCode: v.cityCode, city: v.city,
    barangayCode: v.barangayCode, barangay: v.barangay,
    barangayTyped: v.barangayCode == null,
    zip: v.zip ?? "",
  };
}

/** Ang ipapadala sa server */
export function inputOf(d: AddressDraft): AddressInput {
  return {
    street: cleanAddress(d.street),
    provinceCode: d.provinceCode ?? "",
    cityCode: d.cityCode ?? "",
    barangayCode: d.barangayTyped ? null : d.barangayCode,
    barangay: d.barangayTyped ? cleanAddress(d.barangay) : "",
    zip: cleanAddress(d.zip),
  };
}

/** Pagpalit ng province: binubura ang city at barangay */
export function withProvince(d: AddressDraft, code: string | null, name: string): AddressDraft {
  if (code === d.provinceCode) return d;
  return { ...d, provinceCode: code, province: code ? name : "", cityCode: null, city: "",
    barangayCode: null, barangay: "", barangayTyped: false };
}

/** Pagpalit ng city: binubura ang barangay */
export function withCity(d: AddressDraft, code: string | null, name: string): AddressDraft {
  if (code === d.cityCode) return d;
  return { ...d, cityCode: code, city: code ? name : "", barangayCode: null, barangay: "", barangayTyped: false };
}

/** Pagpili ng barangay sa listahan, o ng "My barangay isn't listed" (typed = true) */
export function withBarangay(d: AddressDraft, code: string | null, name: string, typed = false): AddressDraft {
  if (typed) return { ...d, barangayCode: null, barangay: d.barangayTyped ? d.barangay : "", barangayTyped: true };
  return { ...d, barangayCode: code, barangay: code ? name : "", barangayTyped: false };
}

export type AddressErrors = Partial<Record<
  "addressStreet" | "addressProvince" | "addressCity" | "addressBarangay" | "addressZip" | "address", string
>>;

const ANGLE = /[<>]/;
/** Kapareho ng SupervisorResolver.NO_ANGLE */
export const NO_ANGLE = "Don't use < or >.";

/** Ang mga tseke ng AddressRules (sa form muna, bago ipadala) */
export function validateAddress(d: AddressDraft): AddressErrors {
  const e: AddressErrors = {};
  const street = cleanAddress(d.street);
  if (street.length > STREET_MAX) e.addressStreet = `Keep it under ${STREET_MAX} characters.`;
  else if (ANGLE.test(street)) e.addressStreet = NO_ANGLE;
  if (!d.provinceCode) e.addressProvince = "Choose the province.";
  if (!d.cityCode) e.addressCity = "Choose the city or municipality.";
  if (d.barangayTyped) {
    const b = cleanAddress(d.barangay);
    if (!b) e.addressBarangay = "Choose the barangay.";
    else if (b.length > BARANGAY_MAX) e.addressBarangay = `Keep it under ${BARANGAY_MAX} characters.`;
    else if (ANGLE.test(b)) e.addressBarangay = NO_ANGLE;
  } else if (!d.barangayCode) {
    e.addressBarangay = "Choose the barangay.";
  }
  const zip = cleanAddress(d.zip);
  if (zip && !/^\d{4}$/.test(zip)) e.addressZip = "Enter the 4-digit ZIP code, or leave it blank.";
  if (Object.keys(e).length === 0 && formatDraft(d).length > ADDRESS_MAX) {
    e.addressStreet = "The full address is too long. Shorten the street.";
  }
  return e;
}

/** Ang buong tinype na address (coordinator lang): kapareho ng AddressRules para sa teksto */
export function validateAddressText(text: string, required = true): string | null {
  const t = cleanAddress(text);
  if (!t) return required ? "Enter the address." : null;
  if (t.length > ADDRESS_MAX) return `The address is too long (max ${ADDRESS_MAX} characters).`;
  if (ANGLE.test(t)) return NO_ANGLE;
  return null;
}

export const ADDRESS_ERROR_KEYS = ["addressStreet", "addressProvince", "addressCity", "addressBarangay", "addressZip", "address"] as const;

/** Kunin ang mga error ng address mula sa fieldErrors ng server */
export function addressErrorsOf(fieldErrors: Record<string, string> | null | undefined): AddressErrors {
  const out: AddressErrors = {};
  if (!fieldErrors) return out;
  for (const k of ADDRESS_ERROR_KEYS) {
    if (fieldErrors[k]) out[k] = fieldErrors[k];
  }
  return out;
}

/** Bahagi-bahagi pa ba ang naka-save na address (ang server ang nagpapasya; null = lumang tinype na teksto) */
export function isOldAddress(address: string | null | undefined, parts: AddressView | null | undefined): boolean {
  return !parts && cleanAddress(address) !== "";
}

// ---------------------------------------------------------------------------
// Ang estado ng address sa isang form (iisa para sa lahat ng form)
// ---------------------------------------------------------------------------

/**
 * keep  = lumang tinype na address na hindi binabago (hindi pinipilit ang bagong anyo; ang ibang field ay nase-save)
 * parts = ang bahagi-bahaging form
 * text  = ang buong tinype na address ("Type the full address instead", coordinator lang)
 */
export type AddressMode = "keep" | "parts" | "text";

export interface AddressFormState {
  mode: AddressMode;
  draft: AddressDraft;
  text: string;
  /** ang naka-save na address noong binuksan ang form */
  current: string;
}

export function initialAddressState(address: string | null | undefined, parts: AddressView | null | undefined): AddressFormState {
  const current = cleanAddress(address);
  if (parts) return { mode: "parts", draft: draftOf(parts), text: "", current };
  if (current) return { mode: "keep", draft: { ...EMPTY_ADDRESS }, text: current, current };
  return { mode: "parts", draft: { ...EMPTY_ADDRESS }, text: "", current };
}

/**
 * Ang ipinapadala sa server. Ang "keep" ay ipinapadala ang kasalukuyang teksto (hindi binago = hindi ginagalaw ng
 * server). Kapag hindi required at walang laman ang form (hal. student na wala pang address), walang ipinapadala.
 */
export function addressPayload(s: AddressFormState): { address: string | null; addressParts: AddressInput | null } {
  if (s.mode === "keep") return { address: s.current, addressParts: null };
  if (s.mode === "text") return { address: cleanAddress(s.text), addressParts: null };
  return { address: null, addressParts: inputOf(s.draft) };
}

/** Walang anumang nilagay sa bahagi-bahaging form */
export function isBlankDraft(d: AddressDraft): boolean {
  return !cleanAddress(d.street) && !d.provinceCode && !d.cityCode && !d.barangayCode && !cleanAddress(d.barangay)
    && !cleanAddress(d.zip);
}

/** Ang mga error ng form (bago ipadala) */
export function validateAddressState(s: AddressFormState): AddressErrors {
  if (s.mode === "keep") return {};
  if (s.mode === "text") {
    const err = validateAddressText(s.text);
    return err ? { address: err } : {};
  }
  return validateAddress(s.draft);
}

/** Binago ba ang address (para sa mga form na nagpapadala lang ng binago) */
export function addressChanged(s: AddressFormState, savedParts: AddressView | null | undefined): boolean {
  if (s.mode === "keep") return false;
  if (s.mode === "text") return cleanAddress(s.text) !== s.current;
  const before = savedParts ? inputOf(draftOf(savedParts)) : null;
  return JSON.stringify(before) !== JSON.stringify(inputOf(s.draft));
}

/** Para sa mga lumang draft sa device (dating string ang address) */
export function isAddressState(v: unknown): v is AddressFormState {
  return !!v && typeof v === "object" && "mode" in v && "draft" in v;
}
