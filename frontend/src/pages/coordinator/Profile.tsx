import { useEffect, useState } from "react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { useRefreshKey } from "@/lib/refresh";
import type { CoordinatorProfile } from "@/lib/staffProfile";
import { StaffDetailsSection } from "@/components/profile/StaffDetailsSection";
import { ChangePasswordCard } from "@/components/profile/ChangePasswordCard";
import { ManagedFieldsCard } from "@/components/profile/ManagedFieldsCard";
import { MoreSettingsCard, StaffProfileFrame, StaffTopCard } from "@/components/profile/StaffProfileShell";

export const COORDINATOR_NAME_HINT = "Shown to your students and printed on your reports.";
export const COORDINATOR_MANAGED_REASON = "The director manages these. Ask them if something needs to change.";
export const COORDINATOR_EMAIL_NOTE = "Your email is how you sign in. Ask the director to change it.";

/** Pinapalitan ang pangalan sa itaas (top bar, menu, Dashboard) pagka-save */
function rememberName(name: string) {
  try {
    localStorage.setItem("fullname", name);
  } catch {
    // hindi kritikal
  }
}

/**
 * Batch 27: ang sariling Profile ng coordinator. Nababago: pangalan, contact numbers, posisyon at password.
 * Ang iba ay sa director (may lock at dahilan). Walang kinalaman ang naka-archive na semester.
 */
export default function CoordinatorProfilePage() {
  const [profile, setProfile] = useState<CoordinatorProfile | null>(null);
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const refreshKey = useRefreshKey();

  useEffect(() => {
    let cancelled = false;
    api
      .get<CoordinatorProfile>("/coordinator/profile")
      .then((res) => {
        if (cancelled) return;
        setProfile(res.data);
        setError("");
        rememberName(res.data.fullname);
      })
      .catch((err) => {
        if (!cancelled) setError(getErrorMessage(err, "Couldn't load your profile."));
      });
    return () => {
      cancelled = true;
    };
  }, [refreshKey, attempt]);

  function retry() {
    setError("");
    setAttempt((a) => a + 1);
  }

  const version = profile ? JSON.stringify([profile.fullname, profile.contacts, profile.position]) : "";

  return (
    <StaffProfileFrame loading={!profile} error={error} onRetry={retry}>
      {profile && (
        <div className="flex flex-col gap-4">
          <StaffTopCard name={profile.fullname} role="Coordinator" email={profile.email}
            line={[profile.programAbbreviation ?? profile.programName, profile.collegeName].filter(Boolean).join(" · ")} />
          <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_minmax(0,22rem)]">
            <div className="flex min-w-0 flex-col gap-4">
              <StaffDetailsSection key={version} endpoint="/coordinator/profile/details" details={profile} withPosition
                nameHint={COORDINATOR_NAME_HINT}
                onSaved={(next) => {
                  setProfile(next);
                  rememberName(next.fullname);
                }} />
              <ChangePasswordCard endpoint="/coordinator/profile/password" employeeNumber={profile.employeeNumber} />
            </div>
            <div className="flex min-w-0 flex-col gap-4">
              <ManagedFieldsCard title="Managed by the director" reason={COORDINATOR_MANAGED_REASON} fields={[
                { label: "Email", value: <span className="break-all">{profile.email}</span>, note: COORDINATOR_EMAIL_NOTE },
                { label: "Employee number", value: profile.employeeNumber },
                { label: "Professional titles", value: profile.professionalTitles, note: "Printed after your name on reports." },
                { label: "Program", value: profile.programName },
                { label: "College", value: profile.collegeName },
                { label: "Role", value: "Coordinator" },
                { label: "Can rename, merge and delete skills", value: profile.canEditSkills ? "Yes" : "No" },
              ]} />
              <MoreSettingsCard links={[
                { to: "/settings", label: "Settings", note: "What your students can use, and Backup my data." },
                { to: "/coordinator/reports", label: "Reports", note: "Signatories are set inside each report." },
              ]} />
            </div>
          </div>
        </div>
      )}
    </StaffProfileFrame>
  );
}
