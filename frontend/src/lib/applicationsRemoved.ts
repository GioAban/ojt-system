/**
 * Batch 19: inalis na ang pag-apply ng student sa company. Ang mga lumang link (notification, bookmark) ng
 * "Student applicants" ay papunta na sa Students list na naka-filter sa hindi pa naka-place.
 */
export const OLD_APPLICANTS_TARGET = "/coordinator/students?placement=unplaced";

/** ?tab=applicants (Host Training) o ?tab=applications (mas lumang link) */
export function oldApplicantsTab(tab: string | null): boolean {
  return tab === "applicants" || tab === "applications";
}
