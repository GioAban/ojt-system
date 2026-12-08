import { useContext, useEffect, useState } from "react";
import api from "@/lib/api";
import { SemesterContext } from "@/contexts/semesterContext";

/** Ang sagot ng /student/me (isa bawat session; nililinis kapag nag-iba ang token) */
let studentCache: { token: string; archived: Promise<boolean> } | null = null;

function studentArchived(): Promise<boolean> {
  const token = localStorage.getItem("token") ?? "";
  if (!studentCache || studentCache.token !== token) {
    studentCache = {
      token,
      archived: api
        .get<{ semesterArchived?: boolean }>("/student/me")
        .then((r) => Boolean(r.data?.semesterArchived))
        .catch(() => false),
    };
  }
  return studentCache.archived;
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
