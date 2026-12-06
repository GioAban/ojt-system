/**
 * Batch 18: isang beses na pagpapakita ng mga column (hal. Department ng Company information) kahit naka-save na
 * nakatago. done = nagawa na dati sa browser na ito para sa coordinator na ito: walang babaguhin.
 */
export function revealOnce(hidden: Set<string>, done: boolean, keys: string[]): { hidden: Set<string>; changed: boolean } {
  if (done || !keys.some((k) => hidden.has(k))) return { hidden, changed: false };
  const next = new Set(hidden);
  for (const k of keys) next.delete(k);
  return { hidden: next, changed: true };
}
