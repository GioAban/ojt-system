/**
 * Batch 26: "Course code" → "Course" (label lang). Ang lumang Account history ng bulk edit ay naka-save na pangungusap
 * (hal. "course code, year"); dito lang ito isinasalin kapag ipinapakita. Walang binabago sa database.
 */
const OLD_COURSE_LABEL = /\bcourse code\b/gi;

export function editedDetail(detail: string): string {
  return detail.replace(OLD_COURSE_LABEL, (m) => (m[0] === "C" ? "Course" : "course"));
}
