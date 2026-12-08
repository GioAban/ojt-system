/**
 * Batch 24: mga pangalang nakikita ng tao para sa role at sa nagpadala ng komento. Ang internal na code ("ADMIN" =
 * director) ay hindi kailanman ipinapakita; iisa na lang ang uri ng coordinator (walang "Admin" o "Staff").
 */
export function roleLabel(role: string | null | undefined): string {
  switch ((role ?? "").toUpperCase()) {
    case "ADMIN":
      return "Director";
    case "COORDINATOR":
    case "STAFF":
      return "Coordinator";
    case "STUDENT":
      return "Student";
    default:
      return "";
  }
}

/** Ang lumang COORDINATOR_STAFF na komento ay "Coordinator" din */
export function senderLabel(senderType: string): string {
  return senderType === "STUDENT" ? "Student" : "Coordinator";
}
