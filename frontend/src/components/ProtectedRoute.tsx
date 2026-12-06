import { Navigate } from "react-router-dom";
import { useEffect, useState, type ReactNode } from "react";
import axios from "axios";
import api from "@/lib/api";
import type { StudentProfile } from "@/types/studentProfile";
import { isPasswordOk, markPasswordOk, rememberProfile } from "@/lib/studentSession";
import { isPrivacyOk, markPrivacyOk } from "@/lib/privacy";
import { PrivacyAcknowledge } from "@/components/privacy/PrivacyAcknowledge";

type Gate = "checking" | "ok" | "signin" | "privacy";

/** Batch 16: lumang session ng pansamantalang password; dapat mag-sign in ulit para sa setup */
function endTemporarySession() {
  for (const k of ["token", "email", "fullname", "role", "coordinatorType"]) localStorage.removeItem(k);
}

export default function ProtectedRoute({ children }: { children: ReactNode }) {
  const token = localStorage.getItem("token");
  const isStudent = localStorage.getItem("role") === "STUDENT";

  // Batch 16: ang pansamantalang password ay hindi na nagbibigay ng session (setup page ang dinadaanan), kaya ang
  // natitirang lumang session na ganoon ay ibinabalik sa sign in. Pagkatapos, ang Privacy Notice (isang beses, o
  // kapag nagbago ang bersyon). Wala nang "Complete your profile" na harang: paalala na lang sa Home. Student lang.
  const needsCheck = Boolean(token) && isStudent && (!isPasswordOk() || !isPrivacyOk());
  const [gate, setGate] = useState<Gate>(needsCheck ? "checking" : "ok");

  useEffect(() => {
    if (!needsCheck) return;
    let cancelled = false;

    api
      .get<StudentProfile>("/student/profile")
      .then((res) => {
        if (cancelled) return;
        rememberProfile(res.data);
        if (res.data.mustChangePassword) {
          setGate("signin");
        } else if (!res.data.privacyAcknowledged) {
          markPasswordOk();
          setGate("privacy");
        } else {
          markPasswordOk();
          markPrivacyOk();
          setGate("ok");
        }
      })
      .catch((err) => {
        if (cancelled) return;
        const blocked =
          axios.isAxiosError(err) &&
          err.response?.status === 403 &&
          err.response.data === "PASSWORD_CHANGE_REQUIRED";
        setGate(blocked ? "signin" : "ok");
      });

    return () => {
      cancelled = true;
    };
  }, [needsCheck]);

  useEffect(() => {
    if (!token) return;

    // Magdagdag ng dummy history entry para "matrap" ang back button
    window.history.pushState(null, "", window.location.href);

    const handlePopState = () => {
      // Kapag pinindot ang back, itulak ulit pasulong para manatili dito
      window.history.pushState(null, "", window.location.href);
    };

    window.addEventListener("popstate", handlePopState);

    const handlePageShow = (event: PageTransitionEvent) => {
      if (event.persisted && !localStorage.getItem("token")) {
        window.location.reload();
      }
    };
    window.addEventListener("pageshow", handlePageShow);

    return () => {
      window.removeEventListener("popstate", handlePopState);
      window.removeEventListener("pageshow", handlePageShow);
    };
  }, [token]);

  if (!token) {
    return <Navigate to="/login" replace />;
  }

  if (gate === "signin") {
    endTemporarySession();
    return <Navigate to="/login" replace state={{ setupAgain: true }} />;
  }

  if (gate === "checking") {
    return null;
  }

  if (gate === "privacy") {
    return (
      <PrivacyAcknowledge
        onDone={() => {
          markPrivacyOk();
          setGate("ok");
        }}
      />
    );
  }

  return <>{children}</>;
}
