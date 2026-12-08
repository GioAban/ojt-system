import { useEffect, useState } from "react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { useRefreshKey } from "@/lib/refresh";
import type { DirectorProfile } from "@/lib/staffProfile";
import { StaffDetailsSection } from "@/components/profile/StaffDetailsSection";
import { ChangePasswordCard } from "@/components/profile/ChangePasswordCard";
import { ManagedFieldsCard } from "@/components/profile/ManagedFieldsCard";
import { MoreSettingsCard, StaffProfileFrame, StaffTopCard } from "@/components/profile/StaffProfileShell";

export const DIRECTOR_NAME_HINT =
  "Shown at the top of the app and saved with your changes to the Privacy notice and semester resets.";
export const DIRECTOR_ACCOUNT_REASON =
  "No screen in the app edits the Director account. These can only be changed in the database.";
export const DIRECTOR_EMAIL_NOTE =
  "Your email is how you sign in. It can only be changed in the database: ask the person who manages the system's database.";
export const DIRECTOR_FORGOT_NOTE =
  "Forgot password on the sign-in page doesn't work for the Director account yet. Keep your password somewhere safe.";

function rememberName(name: string) {
  try {
    localStorage.setItem("fullname", name);
  } catch {
    // hindi kritikal
  }
}

/**
 * Batch 27: ang sariling Profile ng director. Nababago: pangalan, contact numbers (sa dati nang directors.contact) at
 * password. Ang email at role ay sa database lang. Director ang nakikitang role (hindi ang internal na code).
 */
export default function DirectorProfilePage() {
  const [profile, setProfile] = useState<DirectorProfile | null>(null);
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const refreshKey = useRefreshKey();

  useEffect(() => {
    let cancelled = false;
    api
      .get<DirectorProfile>("/director/profile")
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

  const version = profile ? JSON.stringify([profile.fullname, profile.contacts]) : "";

  return (
    <StaffProfileFrame loading={!profile} error={error} onRetry={retry}>
      {profile && (
        <div className="flex flex-col gap-4">
          <StaffTopCard name={profile.fullname} role="Director" email={profile.email} />
          <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_minmax(0,22rem)]">
            <div className="flex min-w-0 flex-col gap-4">
              <StaffDetailsSection key={version} endpoint="/director/profile/details" details={profile}
                withPosition={false} director nameHint={DIRECTOR_NAME_HINT}
                onSaved={(next) => {
                  setProfile(next);
                  rememberName(next.fullname);
                }} />
              <ChangePasswordCard endpoint="/director/profile/password" footnote={DIRECTOR_FORGOT_NOTE} />
            </div>
            <div className="flex min-w-0 flex-col gap-4">
              <ManagedFieldsCard title="Account" reason={DIRECTOR_ACCOUNT_REASON} fields={[
                { label: "Email", value: <span className="break-all">{profile.email}</span>, note: DIRECTOR_EMAIL_NOTE },
                { label: "Role", value: "Director" },
              ]} />
              <MoreSettingsCard links={[
                { to: "/settings", label: "Settings", note: "The Privacy notice contact and retention." },
              ]} />
            </div>
          </div>
        </div>
      )}
    </StaffProfileFrame>
  );
}
