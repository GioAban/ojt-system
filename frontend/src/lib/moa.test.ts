import { describe, expect, it } from "vitest";
import { manilaToday, moaDaysLeft, moaInfo, moaLabel, moaStateOf, validWarningDays } from "@/lib/moa";

describe("MOA state (Batch 14)", () => {
  const today = "2026-12-03";

  it("uses the end date inclusively and the coordinator's warning days", () => {
    expect(moaInfo("2026-12-02", 60, today)).toEqual({ state: "expired", daysLeft: -1, label: "Expired 1 day ago" });
    expect(moaInfo("2026-12-03", 60, today).label).toBe("Expires today");
    expect(moaInfo("2026-12-04", 60, today).label).toBe("Expires tomorrow");
    expect(moaInfo("2027-02-01", 60, today).state).toBe("expiring"); // 60 days
    expect(moaInfo("2027-02-02", 60, today).state).toBe("valid"); // 61 days
    expect(moaInfo("2027-01-31", 59, today).state).toBe("expiring");
    expect(moaInfo("2026-11-23", 60, today).label).toBe("Expired 10 days ago");
  });

  it("never colours a missing or unreadable date", () => {
    expect(moaInfo(null, 60, today)).toEqual({ state: "none", daysLeft: null, label: "No MOA date" });
    expect(moaInfo("Dec 1, 2026", 60, today).state).toBe("none");
    expect(moaLabel(70, moaStateOf(70, 60))).toBe("Valid");
  });

  it("counts calendar days across a DST-free year boundary and leap day", () => {
    expect(moaDaysLeft("2028-03-01", "2028-02-28")).toBe(2);
    expect(moaDaysLeft("2027-01-01", "2026-12-31")).toBe(1);
  });

  it("takes today from Asia/Manila, not the device clock", () => {
    // 16:30 UTC = 00:30 the next day in Manila
    expect(manilaToday(new Date("2026-12-03T16:30:00Z"))).toBe("2026-12-04");
    expect(manilaToday(new Date("2026-12-03T15:59:00Z"))).toBe("2026-12-03");
  });

  it("keeps the warning days in range", () => {
    expect(validWarningDays(6)).toBe(60);
    expect(validWarningDays(7)).toBe(7);
    expect(validWarningDays(180)).toBe(180);
    expect(validWarningDays(181)).toBe(60);
    expect(validWarningDays(null)).toBe(60);
    expect(validWarningDays(30.5)).toBe(60);
  });
});
