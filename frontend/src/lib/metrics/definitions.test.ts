import { describe, expect, it } from "vitest";
import { METRICS } from "@/lib/metrics/definitions";
import {
  HEATMAP_WEEKS, HIGH_PROGRESS, HOURS_BUCKETS, INACTIVE_DAYS, LIST_LIMIT, LOW_PROGRESS, PROGRESS_BUCKETS, SCORE_BUCKETS, TOP_COMPANIES,
} from "@/lib/metrics/constants";

/**
 * Batch 12: bawat numero at chart sa Dashboard at Analytics ay may paliwanag (ang "!"), galing sa iisang file.
 * Pumapalya ang test kapag: may card na walang metric, may metric id na wala sa definitions, may paliwanag na kulang,
 * may paliwanag na hindi na ginagamit, o nagbago ang hangganan sa server pero hindi rito.
 */

const CARDS = ["ChartCard", "KpiCard"];
const ids = new Set(Object.keys(METRICS));

// Ang mga source file bilang text (Vite glob, walang node:fs)
const raw = import.meta.glob<string>(["/src/**/*.{ts,tsx}", "!/src/**/*.test.ts"], { query: "?raw", import: "default", eager: true });
const sources = Object.entries(raw).map(([path, text]) => ({ path, text }));
// Ang dalawang Java file na may mga hangganan (wala kapag frontend lang ang checkout)
const java = import.meta.glob<string>(
  ["../../../../backend/src/main/java/com/iodev/practicum/controller/CoordinatorDashboardController.java",
    "../../../../backend/src/main/java/com/iodev/practicum/service/AnalyticsService.java"],
  { query: "?raw", import: "default", eager: true },
);
const dashJava = Object.entries(java).find(([p]) => p.endsWith("CoordinatorDashboardController.java"))?.[1];
const analyticsJava = Object.entries(java).find(([p]) => p.endsWith("AnalyticsService.java"))?.[1];

describe("metric definitions", () => {
  it("every definition is complete", () => {
    for (const [id, m] of Object.entries(METRICS)) {
      for (const field of ["label", "shows", "formula", "includes", "basis"] as const) {
        expect(m[field].trim().length, `${id}.${field}`).toBeGreaterThan(3);
      }
      if ("alsoSee" in m && m.alsoSee) expect(ids.has(m.alsoSee.id), `${id}.alsoSee -> ${m.alsoSee.id}`).toBe(true);
    }
  });

  it("every chart card and KPI names a metric that has a definition", () => {
    let cards = 0;
    for (const { path, text } of sources) {
      if (path.includes("/components/charts/")) continue; // ang mga component mismo
      for (const card of CARDS) {
        const re = new RegExp(`<${card}\\b`, "g");
        for (let m = re.exec(text); m; m = re.exec(text)) {
          cards++;
          // Ang mga prop hanggang sa susunod na "<" (laging una ang metric sa codebase na ito)
          const props = text.slice(m.index + card.length + 1, text.indexOf("<", m.index + 1));
          const where = `${path} @${text.slice(0, m.index).split("\n").length}`;
          expect(props, `${card} without metric= in ${where}`).toMatch(/\bmetric=/);
          const literal = props.match(/\bmetric="([A-Za-z0-9]+)"/);
          if (literal) expect(ids.has(literal[1]), `unknown metric "${literal[1]}" in ${where}`).toBe(true);
        }
      }
    }
    expect(cards).toBeGreaterThan(30);
  });

  it("every definition is used by a card", () => {
    const code = sources.filter((s) => !s.path.endsWith("definitions.ts")).map((s) => s.text).join("\n");
    const unused = [...ids].filter((id) => !code.includes(`"${id}"`));
    expect(unused).toEqual([]);
  });

  it.skipIf(!dashJava || !analyticsJava)("thresholds match the server", () => {
    const dash = dashJava ?? "";
    const analytics = analyticsJava ?? "";
    const num = (src: string, name: string) => Number(src.match(new RegExp(`${name}\\s*=\\s*(\\d+)`))?.[1]);
    expect(num(dash, "LOW_PROGRESS")).toBe(LOW_PROGRESS);
    expect(num(dash, "HIGH_PROGRESS")).toBe(HIGH_PROGRESS);
    expect(num(dash, "INACTIVE_DAYS")).toBe(INACTIVE_DAYS);
    expect(num(dash, "LIST_LIMIT")).toBe(LIST_LIMIT);
    expect(num(analytics, "TOP_COMPANIES")).toBe(TOP_COMPANIES);
    expect(num(analytics, "HEATMAP_WEEKS")).toBe(HEATMAP_WEEKS);
    for (const label of [...PROGRESS_BUCKETS]) expect(dash, `Dashboard bucket ${label}`).toContain(`"${label}"`);
    for (const label of [...HOURS_BUCKETS, ...SCORE_BUCKETS]) expect(analytics, `Analytics bucket ${label}`).toContain(`"${label}"`);
  });
});
