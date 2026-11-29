// Mga criteria sa editor ng Evaluation settings (hiwalay sa component para sa fast refresh)

/** Isang criterion sa editor; key = pansamantalang id sa browser */
export interface CriterionDraft {
  key: string;
  id: number | null;
  category: string;
  name: string;
  /** Final lang: bahagi nito sa 100 */
  weight: string;
  /** Midterm lang: pinakamataas na rating */
  maxScore: string;
}

let seq = 0;
export function newDraft(category: string, defaultMax: number): CriterionDraft {
  seq += 1;
  return { key: `new-${seq}`, id: null, category, name: "", weight: "", maxScore: String(defaultMax) };
}

/** Kabuuan ng weights (Final) */
export function weightTotal(rows: CriterionDraft[]) {
  return Math.round(rows.reduce((t, r) => t + (Number(r.weight) || 0), 0) * 100) / 100;
}
