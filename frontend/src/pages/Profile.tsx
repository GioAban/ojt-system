import { courseLine } from "@/lib/courseLine";
import { useEffect, useRef, useState, type ReactNode } from "react";
import { Link, useLocation } from "react-router-dom";
import { KeyRound, Lock, Mail, MailWarning } from "lucide-react";
import api from "@/lib/api";
import { buttonVariants, Button } from "@/components/ui/button";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { GENDERS, YEARS } from "@/lib/students";
import { cn } from "@/lib/utils";
import type { StudentHomeData, StudentProfile } from "@/types/studentProfile";
import { rememberProfile } from "@/lib/studentSession";
import { DashboardLayout } from "@/components/DashboardLayout";
import ComingSoon from "@/pages/ComingSoon";
import CoordinatorProfilePage from "@/pages/coordinator/Profile";
import DirectorProfilePage from "@/pages/admin/Profile";
import { profileKind } from "@/lib/staffProfile";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { StudentSkillsEditor } from "@/components/skills/StudentSkillsEditor";
import { ProfileSection, type ProfileField } from "@/components/profile/ProfileSection";
import { EmailChangeDialog } from "@/components/profile/EmailChangeDialog";
import { NamePlate } from "@/components/profile/NamePlate";
import { ProfilePhotoCard } from "@/components/profile/ProfilePhotoCard";
import { ProfileAddress } from "@/components/profile/ProfileAddress";
import { useRefreshKey } from "@/lib/refresh";
import { ProfileReminder } from "@/components/student/ProfileReminder";
import { useOwnPhotoVersion } from "@/hooks/useOwnPhotoVersion";
import { PROFILE_LABELS } from "@/lib/profileLabels";
import { goToProfileItem, isReminderKey } from "@/lib/profileReminder";

function formatHours(value: number | null) {
  if (value === null || value === undefined) return "—";
  return Number.isInteger(value) ? String(value) : value.toFixed(2).replace(/\.?0+$/, "");
}

const PERSONAL: ProfileField[] = [
  { key: "firstname", label: "First name", required: true, maxLength: 100, autoComplete: "given-name" },
  { key: "lastname", label: "Last name", required: true, maxLength: 100, autoComplete: "family-name" },
  { key: "middleInitial", label: "Middle initial", maxLength: 3 },
  { key: "gender", label: "Sex at birth", kind: "select", options: GENDERS, required: true },
  { key: "birthday", label: PROFILE_LABELS.birthday, kind: "date", required: true, autoComplete: "bday" },
  { key: "year", label: "Year level", kind: "select", options: YEARS },
  // Batch 16: puwedeng baguhin ng student ang Course code (nasa Account history ang bawat pagbabago)
  { key: "course", label: "Course", required: true, maxLength: 50, hint: "Use your program code, like BSIT" },
];

const CONTACT: ProfileField[] = [
  { key: "contacts", label: PROFILE_LABELS.contacts, kind: "contacts", wide: true,
    hint: "Example: 0917 123 4567. You can add up to 5 numbers. The first one is your primary number." },
  // Batch 29: ang address ay may sariling form (ProfileAddress)
];

const FAMILY: ProfileField[] = [
  { key: "parent", label: PROFILE_LABELS.parent, required: true, maxLength: 255 },
  { key: "guardian", label: PROFILE_LABELS.guardian, maxLength: 255, hint: "If someone other than your parent takes care of you." },
];

function statusTone(status: string) {
  const s = status.trim().toLowerCase();
  if (s === "approved" || s === "completed") return "border-emerald-600/30 bg-emerald-600/10 text-emerald-700 dark:text-emerald-400";
  if (s === "deployed") return "border-blue-600/30 bg-blue-600/10 text-blue-700 dark:text-blue-400";
  return "border-amber-500/40 bg-amber-500/10 text-amber-700 dark:text-amber-400";
}

/** Halagang hindi nababago ng student (may lock at paliwanag) */
function Fixed({ label, value, note }: { label: string; value: ReactNode; note?: string }) {
  return (
    <div className="min-w-0">
      <dt className="flex items-center gap-1 text-xs text-muted-foreground">
        {label}
        <Lock className="h-3 w-3" aria-label={note ?? "Can't be changed here"} />
      </dt>
      <dd className="break-words text-sm font-medium">{value || <span className="font-normal text-muted-foreground">—</span>}</dd>
    </div>
  );
}

function StudentProfileView() {
  const [profile, setProfile] = useState<StudentProfile | null>(null);
  const [error, setError] = useState("");
  const [emailOpen, setEmailOpen] = useState(false);
  const [cancelling, setCancelling] = useState(false);
  const [confirmSent, setConfirmSent] = useState<string | null>(null);
  const [confirming, setConfirming] = useState(false);
  const { hash } = useLocation();

  // Google account na wala pang sariling password (Batch 10): may "Set a password"
  const [googleOnly, setGoogleOnly] = useState(false);

  // Ang kulang sa profile: ang parehong tuntunin ng Home (profileMissing ng /student/requirements), binabasa ulit pagkatapos mag-save
  const [missing, setMissing] = useState<string[] | undefined>(undefined);
  // May skill ba (null = hindi pa alam); binabasa ulit ang kulang kapag nagbago lang ito, hindi sa unang pag-load
  const hasSkills = useRef<boolean | null>(null);
  const photoVersion = useOwnPhotoVersion(profile ? (profile.photoVersion ?? null) : undefined);
  function refreshMissing() {
    api
      .get<StudentHomeData>("/student/requirements")
      .then((res) => setMissing(res.data.profileMissing))
      .catch(() => {
        // walang paalala kapag hindi nabasa (hal. offline); walang naaapektuhan
      });
  }

  const refreshKey = useRefreshKey();
  useEffect(() => {
    api
      .get<StudentHomeData>("/student/requirements")
      .then((res) => setMissing(res.data.profileMissing))
      .catch(() => setMissing(undefined));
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

  // Batch 16: galing sa paalala sa Home (hal. /profile#skills): mag-scroll sa section kapag naka-load na
  const loaded = profile !== null;
  useEffect(() => {
    if (!loaded || !hash) return;
    const target = decodeURIComponent(hash.slice(1));
    // Galing sa isang item ng paalala (hal. /profile#birthday): buksan ang Edit ng card nito
    if (isReminderKey(target)) {
      goToProfileItem(target);
      return;
    }
    const el = document.getElementById(target);
    if (!el) return;
    el.scrollIntoView({ behavior: "smooth", block: "start" });
    el.querySelector<HTMLElement>("input, button, textarea")?.focus({ preventScroll: true });
  }, [loaded, hash]);

  /** Batch 16: ipadala ang link sa kasalukuyang email para mapatunayan ito (kailangan ng Forgot password) */
  async function confirmEmail() {
    setConfirming(true);
    try {
      const res = await api.post<{ sentTo: string }>("/student/profile/email/confirm");
      setConfirmSent(res.data.sentTo);
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't send the link. Please try again."));
    } finally {
      setConfirming(false);
    }
  }

  function saved(next: StudentProfile) {
    setProfile(next);
    rememberProfile(next);
    refreshMissing();
    try {
      // Ang pangalan sa itaas at sa Home
      localStorage.setItem("fullname", `${next.firstname} ${next.lastname}`.trim());
    } catch {
      // hindi kritikal
    }
  }

  async function reloadProfile() {
    try {
      const res = await api.get<StudentProfile>("/student/profile");
      setProfile(res.data);
    } catch {
      // mananatili ang nakikita
    }
  }

  async function cancelEmail() {
    setCancelling(true);
    try {
      const res = await api.delete<StudentProfile>("/student/profile/email");
      setProfile(res.data);
      notify.success("Email change cancelled.");
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't cancel. Please try again."));
    } finally {
      setCancelling(false);
    }
  }

  // Bawat pag-save ay bagong bersyon ng mga section (nagre-reset sa bagong datos)
  const version = profile ? JSON.stringify([profile.firstname, profile.lastname, profile.details]) : "";

  return (
    <DashboardLayout>
      {/* Batch 25: maliit na label lang; ang pangalan sa name plate ang heading ng page */}
      <p className="mb-2 text-sm font-medium text-muted-foreground">Profile</p>
      {error && <p className="text-sm text-destructive">{error}</p>}
      {!profile && !error && (
        <div className="grid gap-4 md:grid-cols-2" aria-busy="true">
          <Skeleton className="mx-auto aspect-[3.3/1] w-full max-w-[1100px] rounded-xl md:col-span-2" />
          <Skeleton className="h-56 w-full" />
          <Skeleton className="h-56 w-full" />
        </div>
      )}
      {profile && (
        <div className="flex flex-col gap-4">
          {/* Paalala kung ano pa ang kulang (pareho ng sa Home, pero walang Later; bawat item ay nagbubukas ng Edit) */}
          <ProfileReminder missing={missing} photoVersion={photoVersion} onProfile />
          <div className="flex flex-col gap-2">
            <NamePlate profile={profile} />
            {/* Batch 25: ang status at ang dating linya, sa ilalim ng plate */}
            <div className="flex flex-wrap items-center gap-x-3 gap-y-1 px-1">
              <span className={cn("rounded-full border px-2.5 py-0.5 text-xs font-medium", statusTone(profile.status))}>
                {profile.status}
              </span>
              <p className="min-w-0 break-words text-sm text-muted-foreground">
                {[profile.studentNumber, courseLine({ subjectCode: profile.details?.course, ojtSubjectCode: profile.details?.ojtSubjectCode }),
                  profile.semester].filter(Boolean).join(" · ")}
              </p>
            </div>
          </div>

          <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_minmax(0,22rem)]">
            <div className="flex min-w-0 flex-col gap-4">
              <ProfileSection key={`personal-${version}`} id="personal" title="Personal details" profile={profile}
                fields={PERSONAL} onSaved={saved}
                description="Use your name as it appears in your school records. It's printed on reports." />
              <ProfileSection key={`contact-${version}`} id="contact" title="Contact and address" profile={profile}
                fields={CONTACT} onSaved={saved}
                footer={<ProfileAddress profile={profile} onSaved={saved} />} />
              <ProfileSection key={`family-${version}`} id="family" title="Parent or guardian" profile={profile}
                fields={FAMILY} onSaved={saved} description="Who we can contact in an emergency." />
            </div>

            <div className="flex min-w-0 flex-col gap-4">
              {/* Batch 38: opsyonal na profile photo (initials kapag wala) */}
              <ProfilePhotoCard firstname={profile.firstname} lastname={profile.lastname} photoVersion={profile.photoVersion} />
              <Card>
                <CardHeader>
                  <CardTitle className="text-base">Assigned to you</CardTitle>
                  <p className="text-xs text-muted-foreground">
                    Set by the system and your coordinator. Contact your coordinator if something is wrong.
                  </p>
                </CardHeader>
                <CardContent>
                  <dl className="grid gap-3">
                    <Fixed label="Semester" value={profile.semester} note="Assigned by the system" />
                    <Fixed label="Coordinator" value={profile.coordinatorName} note="Assigned by the system" />
                    <Fixed label="Company" value={profile.companyName ?? "Not yet assigned"} note="Set by your coordinator" />
                    <Fixed label="Department" value={profile.departmentName ?? (profile.companyName ? "No department" : "Not yet assigned")} note="Set by your coordinator" />
                    <Fixed
                      label="Hours"
                      value={`${formatHours(profile.renderedHours ?? 0)} / ${formatHours(profile.trainingDuration)}`}
                      note="Counted from your checked DTRs"
                    />
                  </dl>
                </CardContent>
              </Card>

              <Card>
                <CardHeader>
                  <CardTitle className="text-base">Account</CardTitle>
                </CardHeader>
                <CardContent className="flex flex-col gap-3">
                  <div className="min-w-0">
                    <p className="text-xs text-muted-foreground">Email</p>
                    <p className="break-all text-sm font-medium">{profile.email}</p>
                    {profile.emailConfirmed === false && !profile.pendingEmail && (
                      <div className="mt-2 rounded-lg border border-amber-300 bg-amber-50 p-2 text-xs text-amber-900 dark:border-amber-800 dark:bg-amber-950/40 dark:text-amber-100">
                        <p className="flex items-start gap-1.5">
                          <MailWarning className="mt-0.5 h-3.5 w-3.5 shrink-0" aria-hidden />
                          <span>
                            {confirmSent
                              ? <>We sent a link to <span className="break-all font-medium">{confirmSent}</span>. Open it to confirm.</>
                              : "Not confirmed yet. Confirm it so you can use Forgot password."}
                          </span>
                        </p>
                        {!confirmSent && (
                          <Button type="button" size="sm" variant="outline" className="mt-2" disabled={confirming}
                            onClick={() => void confirmEmail()}>
                            {confirming ? "Sending..." : "Confirm it"}
                          </Button>
                        )}
                      </div>
                    )}
                    {profile.pendingEmail ? (
                      <div className="mt-2 rounded-lg border bg-muted/40 p-2 text-xs">
                        <p className="flex items-start gap-1.5">
                          <Mail className="mt-0.5 h-3.5 w-3.5 shrink-0" />
                          <span>
                            Waiting for you to confirm <span className="break-all font-medium">{profile.pendingEmail}</span>.
                            Open the link we sent there.
                          </span>
                        </p>
                        <div className="mt-2 flex gap-2">
                          <Button type="button" size="sm" variant="outline" onClick={() => setEmailOpen(true)}>Send again</Button>
                          <Button type="button" size="sm" variant="ghost" disabled={cancelling} onClick={() => void cancelEmail()}>
                            Cancel change
                          </Button>
                        </div>
                      </div>
                    ) : profile.emailChangeAllowed === false ? (
                      <p className="mt-1 text-xs text-muted-foreground">Set a password first to change your email.</p>
                    ) : (
                      <Button type="button" size="sm" variant="outline" className="mt-2" onClick={() => setEmailOpen(true)}>
                        Change email
                      </Button>
                    )}
                  </div>
                  <dl className="grid grid-cols-2 gap-3">
                    <Fixed label="Student ID" value={profile.studentNumber} note="Set by your coordinator" />
                    <Fixed label="Subject code" value={profile.details?.ojtSubjectCode || "—"} note="Set by your coordinator" />
                  </dl>
                  {googleOnly ? (
                    <div className="flex flex-col gap-2 rounded-lg border p-3 sm:flex-row sm:items-center">
                      <KeyRound className="hidden h-5 w-5 shrink-0 text-primary sm:block" aria-hidden="true" />
                      <p className="flex-1 text-xs text-muted-foreground">
                        <span className="font-medium text-foreground">You sign in with Google.</span> Set a password if you
                        also want to sign in with your email or Student ID.
                      </p>
                      <Link to="/change-password" className={buttonVariants({ variant: "outline", size: "sm" })}>
                        Set a password
                      </Link>
                    </div>
                  ) : (
                    <Link to="/change-password" className={buttonVariants({ variant: "outline", size: "sm", className: "w-fit" })}>
                      <KeyRound className="h-3.5 w-3.5" /> Change password
                    </Link>
                  )}
                </CardContent>
              </Card>
            </div>
          </div>

          <div id="skills" className="scroll-mt-20">
          <StudentSkillsEditor
            endpoint="/student/skills"
            searchUrl="/student/skills/search"
            title={PROFILE_LABELS.skills}
            onSaved={(skills) => {
              const now = skills.length > 0;
              if (hasSkills.current !== null && hasSkills.current !== now) refreshMissing();
              hasSkills.current = now;
            }}
            description="Add what you can do, like Excel, Photoshop or Customer service. These help match you with companies."
          />
          </div>

          <EmailChangeDialog
            open={emailOpen}
            currentEmail={profile.email}
            onOpenChange={setEmailOpen}
            onSent={() => void reloadProfile()}
          />
        </div>
      )}
    </DashboardLayout>
  );
}

export default function ProfilePage() {
  // Batch 27: may sariling Profile na rin ang coordinator at ang director
  switch (profileKind(localStorage.getItem("role"))) {
    case "student": return <StudentProfileView />;
    case "coordinator": return <CoordinatorProfilePage />;
    case "director": return <DirectorProfilePage />;
    default: return <ComingSoon title="Profile" />;
  }
}
