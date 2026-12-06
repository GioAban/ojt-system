/**
 * Batch 18: ang Company at Department ng Company information ay magkahiwalay na column. Mga pantulong na walang
 * React (para sa Vitest).
 */

/**
 * Pangalan sa filter ng Department. Kapag walang piniling company, kasama ang company ("IT (Acme)") para
 * makilala ang magkaparehong pangalan ng department sa magkaibang company. Ang "No department yet" (id 0) ay hindi.
 */
export function departmentFilterLabel(
  d: { id: number; companyId: number | null; name: string },
  companies: { id: number; name: string }[],
  companyChosen: boolean,
): string {
  if (companyChosen || d.id === 0 || d.companyId === null) return d.name;
  const company = companies.find((c) => c.id === d.companyId)?.name;
  return company ? `${d.name} (${company})` : d.name;
}
