/** Batch 13: pagpapakita at pagsusuri ng required hours (iisa para sa cell, bulk at Settings) */

/** "486 h" na walang .00 */
export function formatHoursValue(v: number | null | undefined) {
  if (v === null || v === undefined) return null;
  return `${Number.isInteger(v) ? v : Number(v.toFixed(2))} h`;
}

/** Wastong required hours: gaya ng server (higit sa 0, hanggang 5000, hanggang 2 decimal); null kapag tama */
export function requiredHoursError(v: string) {
  const t = v.trim();
  if (!t) return "Enter the required hours.";
  const n = Number(t);
  if (!Number.isFinite(n) || n <= 0) return "Required hours must be greater than 0.";
  if (n > 5000) return "Required hours can't exceed 5000.";
  if (!/^\d+(\.\d{1,2})?$/.test(t)) return "Use at most 2 decimal places.";
  return null;
}
