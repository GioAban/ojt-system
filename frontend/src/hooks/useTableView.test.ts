import { describe, expect, it } from "vitest";
import { ariaSort, formatSort, parseSort } from "@/hooks/useTableView";

describe("table sort in the URL", () => {
  const allowed = ["company", "department", "moaStart"];

  it("round-trips up to two keys", () => {
    const keys = parseSort("company:asc,moaStart:desc", allowed);
    expect(keys).toEqual([{ field: "company", desc: false }, { field: "moaStart", desc: true }]);
    expect(formatSort(keys)).toBe("company:asc,moaStart:desc");
  });

  it("drops unknown fields, duplicates and a third key", () => {
    expect(parseSort("bogus:asc,company:desc,company:asc,department,moaStart", allowed))
      .toEqual([{ field: "company", desc: true }, { field: "department", desc: false }]);
    expect(parseSort("", allowed)).toEqual([]);
    expect(parseSort(null, allowed)).toEqual([]);
  });

  it("gives aria-sort for the header", () => {
    const keys = parseSort("department:desc", allowed);
    expect(ariaSort(keys, "department")).toBe("descending");
    expect(ariaSort(keys, "company")).toBeUndefined();
  });
});
