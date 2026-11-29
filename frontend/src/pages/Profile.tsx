import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { KeyRound } from "lucide-react";
import api from "@/lib/api";
import { buttonVariants } from "@/components/ui/button";
import { getErrorMessage } from "@/lib/errors";
import type { StudentProfile } from "@/types/studentProfile";
import { rememberProfile } from "@/lib/studentSession";
import { DashboardLayout } from "@/components/DashboardLayout";
import ComingSoon from "@/pages/ComingSoon";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { StudentSkillsEditor } from "@/components/skills/StudentSkillsEditor";
import { useRefreshKey } from "@/lib/refresh";

function formatHours(value: number | null) {
  if (value === null || value === undefined) return "—";
  return Number.isInteger(value) ? String(value) : value.toFixed(2).replace(/\.?0+$/, "");
}

function StudentProfileView() {
  const [profile, setProfile] = useState<StudentProfile | null>(null);
  const [error, setError] = useState("");

  // Google account na wala pang sariling password (Batch 10): may "Set a password"
  const [googleOnly, setGoogleOnly] = useState(false);

  const refreshKey = useRefreshKey();
  useEffect(() => {
    api
      .get<{ passwordLogin: boolean }>("/student/password/status")
      .then((res) => setGoogleOnly(res.data.passwordLogin === false))
      .catch(() => setGoogleOnly(false));
    api
      .get<StudentProfile>("/student/profile")
      .then((res) => {
        setProfile(res.data);
        rememberProfile(res.data);
      })
      .catch((err) => setError(getErrorMessage(err, "Failed to load your profile.")));
  }, [refreshKey]);

  const rows: [string, string][] = profile
    ? [
        ["Student Number", profile.studentNumber],
        ["Email", profile.email],
        ["Status", profile.status],
        ["Semester", profile.semester ?? "—"],
        ["Coordinator", profile.coordinatorName ?? "—"],
        ["Company", profile.companyName ?? "Not yet assigned"],
        ["Department", profile.departmentName ?? "Not yet assigned"],
        [
          "Hours",
          `${formatHours(profile.renderedHours ?? 0)} / ${formatHours(profile.trainingDuration)}`,
        ],
      ]
    : [];

  return (
    <DashboardLayout>
      <h1 className="mb-6 text-xl font-bold tracking-tight sm:text-2xl">Profile</h1>
      {error && <p className="text-sm text-red-500">{error}</p>}
      {profile && (
        <Card>
          <CardHeader>
            <CardTitle>
              {profile.firstname} {profile.lastname}
            </CardTitle>
          </CardHeader>
          <CardContent className="grid gap-3 sm:grid-cols-2">
            {rows.map(([label, value]) => (
              <div key={label}>
                <p className="text-xs text-muted-foreground">{label}</p>
                <p className="text-sm font-medium">{value}</p>
              </div>
            ))}
          </CardContent>
        </Card>
      )}
      {profile && googleOnly && (
        <Card className="mt-4">
          <CardContent className="flex flex-col gap-3 sm:flex-row sm:items-center">
            <KeyRound className="hidden h-5 w-5 shrink-0 text-primary sm:block" aria-hidden="true" />
            <p className="flex-1 text-sm">
              <span className="font-medium">You sign in with Google.</span>{" "}
              <span className="text-muted-foreground">
                Set a password if you also want to sign in with your email or Student ID (for example on a shared
                computer).
              </span>
            </p>
            <Link to="/change-password" className={buttonVariants({ variant: "outline" })}>
              Set a password
            </Link>
          </CardContent>
        </Card>
      )}
      {profile && (
        <StudentSkillsEditor
          className="mt-4"
          endpoint="/student/skills"
          searchUrl="/student/skills/search"
          description="Add what you can do, like Excel, Photoshop or Customer service. These help match you with companies."
        />
      )}
    </DashboardLayout>
  );
}

export default function ProfilePage() {
  if (localStorage.getItem("role") === "STUDENT") return <StudentProfileView />;
  return <ComingSoon title="Profile" />;
}
