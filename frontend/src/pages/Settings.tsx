import ComingSoon from "@/pages/ComingSoon";
import CoordinatorSettingsPage from "@/pages/coordinator/Settings";

function currentRole(): string | null {
  try {
    return localStorage.getItem("role");
  } catch {
    return null;
  }
}

/** /settings: may sariling Settings ang coordinator; ang iba ay wala pa */
export default function SettingsPage() {
  return currentRole() === "COORDINATOR" ? <CoordinatorSettingsPage /> : <ComingSoon title="Settings" />;
}
