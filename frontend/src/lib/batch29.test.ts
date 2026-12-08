import { describe, expect, it } from "vitest";
import {
  addressChanged, addressErrorsOf, addressPayload, barangayDisplay, cityDisplay, draftOf, EMPTY_ADDRESS, formatAddress,
  formatDraft, initialAddressState, inputOf, isAddressState, isOldAddress, locationOf, NO_ANGLE, validateAddress,
  validateAddressState, withBarangay, withCity, withProvince, type AddressDraft, type AddressView,
} from "@/lib/address";
import { BARANGAY_NOT_LISTED, barangayOptions, cityOptions, provinceOptions, type PsgcIndex, type PsgcProvinceFile } from "@/lib/psgc";

/**
 * Batch 29: pormal na address. Gawa-gawang address at listahan lang. Ang formatter ay sinusubok sa parehong listahan
 * ng kaso ng server (AddressFormat.java).
 */
const raw = import.meta.glob<string>(
  ["../../../backend/src/test/resources/batch29/address-format-cases.json"],
  { query: "?raw", import: "default", eager: true },
);
const cases = JSON.parse(Object.values(raw)[0] ?? "{}") as {
  format: { in: (string | null)[]; out: string }[];
  city: { in: string; out: string }[];
};
const java = import.meta.glob<string>(
  ["../../../backend/src/main/java/com/iodev/practicum/service/{AddressRules,SupervisorResolver}.java"],
  { query: "?raw", import: "default", eager: true },
);
const server = Object.values(java).join("\n");

const view: AddressView = {
  street: "7 Mabini Rd", provinceCode: "9900100000", province: "Lalawigan Demo", cityCode: "9900101000",
  city: "City of Bayanihan", barangayCode: "9900101001", barangay: "Poblacion", zip: "2428",
};
const filled: AddressDraft = draftOf(view);

describe("Batch 29: the formatter (shared cases with the server)", () => {
  it("formats every shared case the same way", () => {
    expect(cases.format.length).toBeGreaterThanOrEqual(8);
    for (const c of cases.format) {
      const [street, barangay, city, province, zip] = c.in;
      expect(formatAddress(street, barangay, city, province, zip)).toBe(c.out);
    }
    for (const c of cases.city) expect(cityDisplay(c.in)).toBe(c.out);
  });

  it("adds Brgy. once and never recases", () => {
    expect(barangayDisplay("Barangay 123")).toBe("Brgy. 123");
    expect(barangayDisplay("brgy. Sto. Niño")).toBe("Brgy. Sto. Niño");
    expect(barangayDisplay("De Leon")).toBe("Brgy. De Leon");
    expect(formatDraft(filled)).toBe("7 Mabini Rd, Brgy. Poblacion, Bayanihan City, Lalawigan Demo 2428");
    expect(locationOf("City of Bayanihan", "Lalawigan Demo")).toBe("Bayanihan City, Lalawigan Demo");
  });

  it("uses the server's messages", () => {
    expect(server).toContain(`"${NO_ANGLE}"`);
    for (const m of ["Choose the province.", "Choose the city or municipality.", "Choose the barangay.",
      "Enter the 4-digit ZIP code, or leave it blank.", "The full address is too long. Shorten the street."]) {
      expect(server).toContain(m);
    }
  });
});

describe("Batch 29: the cascading lists", () => {
  it("clears the city and barangay when the province changes, and the barangay when the city changes", () => {
    const p = withProvince(filled, "9900200000", "Probinsya Dos");
    expect(p).toMatchObject({ provinceCode: "9900200000", province: "Probinsya Dos", cityCode: null, city: "", barangayCode: null, barangay: "" });
    expect(p.street).toBe("7 Mabini Rd");
    expect(p.zip).toBe("2428");
    const c = withCity(filled, "9900102000", "Masagana");
    expect(c).toMatchObject({ provinceCode: "9900100000", cityCode: "9900102000", barangayCode: null, barangay: "" });
    // Parehong pinili: walang binubura
    expect(withProvince(filled, filled.provinceCode, "x")).toBe(filled);
    expect(withCity(filled, filled.cityCode, "x")).toBe(filled);
  });

  it("handles a barangay that isn't listed", () => {
    const typed = withBarangay(filled, null, "", true);
    expect(typed).toMatchObject({ barangayTyped: true, barangayCode: null, barangay: "" });
    const named = { ...typed, barangay: "  Bagong Silang " };
    expect(inputOf(named)).toMatchObject({ barangayCode: null, barangay: "Bagong Silang" });
    expect(validateAddress(typed).addressBarangay).toBe("Choose the barangay.");
    expect(validateAddress(named)).toEqual({});
    expect(validateAddress({ ...named, barangay: "a<b" }).addressBarangay).toBe(NO_ANGLE);
    // Pagbalik sa listahan
    expect(withBarangay(named, "9900101002", "San Isidro")).toMatchObject({ barangayTyped: false, barangay: "San Isidro" });
  });

  it("searches the official city name too, and keeps \"isn't listed\" last", () => {
    const index: PsgcIndex = {
      version: "TEST", source: "made up",
      provinces: [
        { code: "9900200000", name: "Probinsya Dos", cities: [{ code: "9900201000", name: "Maligaya" }] },
        { code: "9900100000", name: "Lalawigan Demo", cities: [
          { code: "9900102000", name: "Masagana" }, { code: "9900101000", name: "City of Bayanihan" }] },
      ],
    };
    expect(provinceOptions(index).map((o) => o.label)).toEqual(["Lalawigan Demo", "Probinsya Dos"]);
    const cities = cityOptions(index, "9900100000");
    expect(cities.map((o) => o.label)).toEqual(["Bayanihan City", "Masagana"]);
    expect(cities[0].keywords).toBe("City of Bayanihan");
    expect(cityOptions(index, null)).toEqual([]);
    const file: PsgcProvinceFile = { version: "TEST", province: "9900100000",
      cities: { "9900101000": [["9900101002", "San Isidro"], ["9900101001", "Poblacion"]] } };
    const brgys = barangayOptions(file, "9900101000");
    expect(brgys.map((o) => o.label)).toEqual(["Poblacion", "San Isidro", "My barangay isn't listed"]);
    expect(brgys.at(-1)).toMatchObject({ value: BARANGAY_NOT_LISTED, sticky: true });
  });
});

describe("Batch 29: the form", () => {
  it("lists every required part and checks the ZIP and street", () => {
    const e = validateAddress(EMPTY_ADDRESS);
    expect(Object.keys(e).sort()).toEqual(["addressBarangay", "addressCity", "addressProvince"]);
    expect(validateAddress({ ...filled, zip: "123" }).addressZip).toBeTruthy();
    expect(validateAddress({ ...filled, zip: "" })).toEqual({});
    expect(validateAddress({ ...filled, street: "x".repeat(151) }).addressStreet).toBeTruthy();
    expect(validateAddress({ ...filled, street: "<b>" }).addressStreet).toBe(NO_ANGLE);
  });

  it("keeps an old typed address untouched unless Update address is used", () => {
    const old = initialAddressState("Km 5, Old Highway", null);
    expect(old.mode).toBe("keep");
    expect(validateAddressState(old)).toEqual({});
    expect(addressPayload(old)).toEqual({ address: "Km 5, Old Highway", addressParts: null });
    expect(addressChanged(old, null)).toBe(false);
    // "Update address": walang laman ang form; required ang mga bahagi
    const updating = { ...old, mode: "parts" as const };
    expect(Object.keys(validateAddressState(updating))).toContain("addressProvince");
  });

  it("sends the parts for a structured address and the text for a typed one", () => {
    const s = initialAddressState("7 Mabini Rd, Brgy. Poblacion, Bayanihan City, Lalawigan Demo 2428", view);
    expect(s.mode).toBe("parts");
    expect(addressPayload(s)).toEqual({ address: null, addressParts: inputOf(filled) });
    expect(addressChanged(s, view)).toBe(false);
    expect(addressChanged({ ...s, draft: { ...s.draft, zip: "2429" } }, view)).toBe(true);
    const text = { ...s, mode: "text" as const, text: " Unit 5,  1 Abroad Rd " };
    expect(addressPayload(text)).toEqual({ address: "Unit 5, 1 Abroad Rd", addressParts: null });
    expect(validateAddressState({ ...text, text: "" })).toEqual({ address: "Enter the address." });
    expect(initialAddressState(null, null).mode).toBe("parts");
  });

  it("reads the server's errors per part", () => {
    expect(addressErrorsOf({ addressCity: "Choose the city or municipality.", name: "x" }))
      .toEqual({ addressCity: "Choose the city or municipality." });
  });

  it("shows the nudge only for an old typed address", () => {
    expect(isOldAddress("Km 5, Old Highway", null)).toBe(true);
    expect(isOldAddress("7 Mabini Rd, Brgy. Poblacion", view)).toBe(false);
    expect(isOldAddress("", null)).toBe(false);
    expect(isOldAddress(null, undefined)).toBe(false);
  });

  it("ignores an old saved draft's typed address", () => {
    expect(isAddressState("old typed text")).toBe(false);
    expect(isAddressState(initialAddressState(null, null))).toBe(true);
  });
});
