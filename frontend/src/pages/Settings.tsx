import ComingSoon from "@/pages/ComingSoon";
import CoordinatorSettingsPage from "@/pages/coordinator/Settings";
import DirectorSettingsPage from "@/pages/admin/Settings";

function currentRole(): string | null {
  try {
    return localStorage.getItem("role");
  } catch {
    return null;
  }
}

/** /settings: may sariling Settings ang coordinator at (Batch 23) ang director; ang iba ay wala pa */
export default function SettingsPage() {
  const role = currentRole();
  if (role === "COORDINATOR") return <CoordinatorSettingsPage />;
  if (role === "ADMIN") return <DirectorSettingsPage />;
  return <ComingSoon title="Settings" />;
}
