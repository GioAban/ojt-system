/** Tracking na nakabukas sa isang student (tamang tab, hinahanap, at naka-highlight ang row) */
export function trackingHref(student: { id: number; studentNumber: string }, tab: "initial" | "pre" | "post") {
  const q = new URLSearchParams({ tab, q: student.studentNumber, focus: String(student.id) });
  return `/coordinator/tracking?${q.toString()}`;
}

/** Ang tab ayon sa status (kapareho ng StudentComplianceService.trackingTab sa server) */
export function trackingTabFor(status: string | null | undefined): "initial" | "pre" | "post" {
  const s = (status ?? "").trim().toLowerCase();
  if (s === "approved" || s === "deployed") return "pre";
  if (s === "completed") return "post";
  return "initial";
}
