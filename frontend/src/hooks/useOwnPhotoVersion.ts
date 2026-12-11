import { useEffect, useState, useSyncExternalStore } from "react";
import { studentMe } from "@/hooks/useSemesterReadOnly";

/**
 * Batch 38: ang version ng sariling profile photo ng student, iisa sa buong app (Profile card at menu). Ang simula ay
 * mula sa /student/me (isang tawag bawat session); pagkatapos mag-upload o mag-alis, setOwnPhotoVersion ang
 * nagpapalit nito agad sa lahat ng nakabukas.
 */
let latest: { token: string; version: string | null } | null = null;
const listeners = new Set<() => void>();

export function setOwnPhotoVersion(version: string | null) {
  latest = { token: localStorage.getItem("token") ?? "", version };
  listeners.forEach((l) => l());
}

function subscribe(l: () => void) {
  listeners.add(l);
  return () => {
    listeners.delete(l);
  };
}

function snapshot() {
  return latest && latest.token === (localStorage.getItem("token") ?? "") ? latest : null;
}

/** @param known ang alam na ng pahina (hal. mula sa /student/profile); ang huling pinalitan ang nananaig */
export function useOwnPhotoVersion(known?: string | null): string | null {
  const changed = useSyncExternalStore(subscribe, snapshot, () => null);
  const [fromMe, setFromMe] = useState<string | null>(null);
  const isStudent = localStorage.getItem("role") === "STUDENT";

  useEffect(() => {
    if (!isStudent || known !== undefined) return;
    let live = true;
    void studentMe().then((m) => live && setFromMe(m.photoVersion ?? null));
    return () => {
      live = false;
    };
  }, [isStudent, known]);

  if (changed) return changed.version;
  return known !== undefined ? known : fromMe;
}

/**
 * Gaya ng useOwnPhotoVersion, pero undefined habang hindi pa alam (o hindi nabasa ang /student/me, hal. offline),
 * para hindi magpakita ng "Add a profile photo" bago malaman kung may photo na.
 */
export function useOwnPhotoState(): string | null | undefined {
  const changed = useSyncExternalStore(subscribe, snapshot, () => null);
  const [fromMe, setFromMe] = useState<string | null | undefined>(undefined);
  const isStudent = localStorage.getItem("role") === "STUDENT";

  useEffect(() => {
    if (!isStudent) return;
    let live = true;
    void studentMe().then((m) => live && setFromMe(m.photoVersion === undefined ? undefined : m.photoVersion));
    return () => {
      live = false;
    };
  }, [isStudent]);

  if (changed) return changed.version;
  return fromMe;
}
