import { describe, expect, it } from "vitest";
import { SKILL_MAX_PER_COMPANY, companySkillsProblem } from "@/lib/skills";
import { accountStateOf, ACCOUNT_STATE_LABEL } from "@/lib/accountState";

describe("company skills (Batch 14)", () => {
  it("accepts a normal list and duplicates written differently", () => {
    expect(companySkillsProblem(["Excel", "React JS", "reactjs"], [])).toBeNull();
  });

  it("rejects empty, too long, ; and , in new names, and more than 30", () => {
    expect(companySkillsProblem(["  "], [])).toMatch(/empty/);
    expect(companySkillsProblem(["x".repeat(41)], [])).toMatch(/under 41/);
    expect(companySkillsProblem(["C; C++"], [])).toMatch(/; or ,/);
    expect(companySkillsProblem(["a, b"], [])).toMatch(/; or ,/);
    const many = Array.from({ length: SKILL_MAX_PER_COMPANY + 1 }, (_, i) => `Skill ${i}`);
    expect(companySkillsProblem(many, [])).toMatch(/up to 30/);
  });

  it("keeps an existing name with ; and lets an old list over 30 shrink", () => {
    expect(companySkillsProblem(["R&D; Ops"], ["R&D; Ops"])).toBeNull();
    const old = Array.from({ length: 35 }, (_, i) => `Skill ${i}`);
    expect(companySkillsProblem(old.slice(0, 34), old)).toBeNull();
    expect(companySkillsProblem([...old, "New"], old)).toMatch(/up to 30/);
  });
});

describe("account state badge (Batch 14)", () => {
  it("maps rows, including older rows without accountState", () => {
    expect(accountStateOf({ accountState: "IMPORTED", registered: false })).toBe("IMPORTED");
    expect(accountStateOf({ registered: true })).toBe("REGISTERED");
    expect(accountStateOf({ registered: false })).toBe("NOT_REGISTERED");
    // Batch 16: wala nang "Registration pending"
    expect(Object.keys(ACCOUNT_STATE_LABEL)).not.toContain("PENDING");
  });
});
