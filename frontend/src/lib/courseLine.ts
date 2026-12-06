/**
 * Batch 16: "BSIT · C223-C224" (Course code at Subject code; o isa lang kapag isa lang ang mayroon);
 * para sa header ng review dialog at sa Tracking.
 */
export function courseLine(s: { subjectCode?: string | null; ojtSubjectCode?: string | null }) {
  const course = s.subjectCode?.trim() ?? "";
  const subject = s.ojtSubjectCode?.trim() ?? "";
  return [course, subject].filter(Boolean).join(" · ");
}
