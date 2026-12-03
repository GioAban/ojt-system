import type { StudentProfile } from "@/types/studentProfile";

/** Alalahanin kung sino ang nakapag-verify na hindi na kailangang magpalit ng password */
export function passwordKey() {
  return `pw_ok:${localStorage.getItem("email") ?? ""}`;
}

export function markPasswordOk() {
  try {
    sessionStorage.setItem(passwordKey(), "1");
  } catch {
    // walang storage: titingnan na lang ulit
  }
}

export function isPasswordOk() {
  try {
    return sessionStorage.getItem(passwordKey()) === "1";
  } catch {
    return false;
  }
}

/** Alalahanin sa session na kumpleto na ang profile (o hindi kailangan) */
function profileKey() {
  return `profile_ok:${localStorage.getItem("email") ?? ""}`;
}

export function markProfileOk() {
  try {
    sessionStorage.setItem(profileKey(), "1");
  } catch {
    // walang storage: titingnan na lang ulit
  }
}

export function isProfileOk() {
  try {
    return sessionStorage.getItem(profileKey()) === "1";
  } catch {
    return false;
  }
}

/** Itinatabi ang kailangan ng sidebar (anong mga link ang ipapakita) */
export function rememberProfile(p: StudentProfile) {
  try {
    localStorage.setItem("student_status", p.status ?? "");
    localStorage.setItem("has_company", String(Boolean(p.companyName)));
    // Para sa badge ng semester sa Home kahit iyon lang ang nasa cache
    localStorage.setItem("student_semester", p.semester ?? "");
    // Batch 15: pangalan ng coordinator para sa Home (offline)
    localStorage.setItem("student_coordinator", p.coordinatorName ?? "");
  } catch {
    // hindi kritikal
  }
}

/** Pangalan ng coordinator na huling nakita (pill sa Home): "" = walang coordinator, null = hindi pa alam */
export function rememberedCoordinator(): string | null {
  try {
    return localStorage.getItem("student_coordinator");
  } catch {
    return null;
  }
}

/** Itinatabi ang pangalan ng coordinator mula sa Home (para sa susunod na pagbukas nang offline) */
export function rememberCoordinator(name: string | null | undefined) {
  try {
    localStorage.setItem("student_coordinator", name ?? "");
  } catch {
    // hindi kritikal
  }
}

/** Semester na huling nakita (badge sa Home); "" kapag wala */
export function rememberedSemester() {
  try {
    return localStorage.getItem("student_semester") ?? "";
  } catch {
    return "";
  }
}
