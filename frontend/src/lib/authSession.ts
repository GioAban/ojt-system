import { setAuthExpired } from "@/offline/connection";
import { deleteCachedForOwner } from "@/offline/db";
import { setSharedDevice } from "@/offline/session";
import { refreshSyncSummary } from "@/offline/syncSummary";

/** Ang sagot ng login (password o Google) */
export interface AuthData {
  token: string;
  email: string;
  fullname: string;
  role: string;
  /** Batch 24: hindi na ginagamit (iisang uri ng coordinator); null mula sa server */
  coordinatorType?: string | null;
  mustChangePassword?: boolean;
}

/**
 * Sinisimulan ang session sa device na ito (parehong hakbang para sa password at Google).
 * shared = "This is a shared computer": walang itatabi sa device sa session na ito.
 */
export function startSession(data: AuthData, shared = false) {
  localStorage.setItem("token", data.token);
  localStorage.setItem("email", data.email);
  localStorage.setItem("fullname", data.fullname);
  localStorage.setItem("role", data.role);
  // Batch 24: wala nang coordinatorType; tinatanggal ang luma
  localStorage.removeItem("coordinatorType");
  setSharedDevice(shared);
  if (shared) void deleteCachedForOwner(String(data.email ?? "").toLowerCase());
  setAuthExpired(false);
  void refreshSyncSummary();
}

export function homeFor(role: string | null) {
  return role === "STUDENT" ? "/student/home" : "/dashboard";
}
