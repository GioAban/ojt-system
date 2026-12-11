import { useContext, useEffect, useState } from "react";
import api from "@/lib/api";
import { SemesterContext } from "@/contexts/semesterContext";

/** Ang kailangan mula sa /student/me (Batch 38: pati ang version ng profile photo para sa menu) */
export interface StudentMe { semesterArchived?: boolean; photoVersion?: string | null }

/** Ang sagot ng /student/me (isa bawat session; nililinis kapag nag-iba ang token) */
let studentCache: { token: string; me: Promise<StudentMe> } | null = null;

export function studentMe(): Promise<StudentMe> {
  const token = localStorage.getItem("token") ?? "";
  if (!studentCache || studentCache.token !== token) {
    studentCache = {
      token,
      me: api
        .get<StudentMe>("/student/me")
        .then((r) => r.data ?? {})
        .catch(() => ({})),
    };
  }
  return studentCache.me;
}

function studentArchived(): Promise<boolean> {
  return studentMe().then((m) => Boolean(m.semesterArchived));
}

/**
 * Batch 24: read-only ang pahina kapag naka-archive ang semester. Coordinator: ang napiling semester sa top nav.
 * Student: ang sariling semester (mula sa /student/me). Director: hindi (walang ganitong mga pahina).
 */
export function useSemesterReadOnly(): { readOnly: boolean; role: "COORDINATOR" | "STUDENT" | "OTHER" } {
  const role = localStorage.getItem("role");
  // Walang provider (hal. sa labas ng SemesterLayout): hindi read-only
  const coordinatorReadOnly = useContext(SemesterContext)?.readOnly ?? false;
  const [student, setStudent] = useState(false);

  useEffect(() => {
    if (role !== "STUDENT") return;
    let live = true;
    void studentArchived().then((a) => live && setStudent(a));
    return () => {
      live = false;
    };
  }, [role]);

  if (role === "COORDINATOR") return { readOnly: coordinatorReadOnly, role: "COORDINATOR" };
  if (role === "STUDENT") return { readOnly: student, role: "STUDENT" };
  return { readOnly: false, role: "OTHER" };
}
