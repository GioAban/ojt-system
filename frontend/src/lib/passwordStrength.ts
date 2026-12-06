/** Batch 16: payak na sukat ng password para sa setup (gabay lang; ang server ang tunay na sumusuri) */
export type StrengthLevel = "weak" | "okay" | "strong";

export function passwordStrength(pw: string): { level: StrengthLevel; label: string } {
  let kinds = 0;
  if (/[a-z]/.test(pw)) kinds++;
  if (/[A-Z]/.test(pw)) kinds++;
  if (/[0-9]/.test(pw)) kinds++;
  if (/[^A-Za-z0-9]/.test(pw)) kinds++;
  if (pw.length < 8 || kinds <= 1) return { level: "weak", label: "Weak" };
  if (pw.length >= 12 && kinds >= 3) return { level: "strong", label: "Strong" };
  return { level: "okay", label: "Okay" };
}
