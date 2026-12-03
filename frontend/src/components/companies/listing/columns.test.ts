import { describe, expect, it } from "vitest";
import { LISTING_COLUMNS, LISTING_SORT_FIELDS } from "@/components/companies/listing/columns";
import { COMPANY_INFO_COLUMNS, SORT_FIELDS } from "@/components/company-info/columns";

/**
 * Batch 13: ang ayos at export ay may whitelist sa server. Pumapalya ang test kapag may column sa frontend na
 * hindi kilala ng server (400 "Unknown sort field" o nawawalang column sa export).
 */
const java = import.meta.glob<string>(
  ["../../../../../backend/src/main/java/com/iodev/practicum/service/CompanyListingService.java",
    "../../../../../backend/src/main/java/com/iodev/practicum/service/CompanyInfoListService.java",
    "../../../../../backend/src/main/java/com/iodev/practicum/service/CompanyInfoExportService.java",
    "../../../../../backend/src/main/java/com/iodev/practicum/controller/CompanyListingController.java"],
  { query: "?raw", import: "default", eager: true },
);
const file = (name: string) => Object.entries(java).find(([p]) => p.endsWith(name))?.[1];
const listing = file("CompanyListingService.java");
const info = file("CompanyInfoListService.java");
const infoExport = file("CompanyInfoExportService.java");
const listingExport = file("CompanyListingController.java");

describe.skipIf(!listing || !info || !infoExport || !listingExport)("table columns match the server", () => {
  it("every sortable column of the Company & department list is in the server whitelist", () => {
    for (const f of LISTING_SORT_FIELDS) expect(listing, f).toContain(`SORT_FIELDS.put("${f}"`);
  });

  it("every sortable column of Company information is in the server whitelist", () => {
    for (const f of SORT_FIELDS) expect(info, f).toContain(`SORT_FIELDS.put("${f}"`);
  });

  it("every column can be exported", () => {
    for (const c of LISTING_COLUMNS) expect(listingExport, c.key).toContain(`COLUMNS.put("${c.key}"`);
    for (const c of COMPANY_INFO_COLUMNS) expect(infoExport, c.key).toContain(`COLUMNS.put("${c.key}"`);
  });
});
