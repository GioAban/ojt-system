import { useEffect, useState } from "react";
import api from "@/lib/api";

/**
 * Detalye ng Privacy Notice mula sa server (GET /public/privacy).
 * Batch 23: ang contact at retention ay itinatakda ng director sa Settings (wala na sa env). Walang contact =
 * "Please contact your coordinator." Hindi kailanman ipinapakita ang lumang placeholder na nasa bracket.
 */
export interface PrivacyContact {
  name: string | null;
  position: string | null;
  email: string;
  phone: string | null;
}

export interface PrivacyInfo {
  contact: PrivacyContact | null;
  retention: string;
  version: string;
}

/** Kapareho ng PrivacyNoticeService.DEFAULT_RETENTION sa server */
export const DEFAULT_RETENTION = "as long as the university needs them for your OJT and its records rules";

/** Habang naglo-load o kapag hindi maabot ang server: walang contact (coordinator) at ang default na retention */
export const PRIVACY_FALLBACK: PrivacyInfo = { contact: null, retention: DEFAULT_RETENTION, version: "" };

let cached: PrivacyInfo | null = null;

/** Pagkatapos mag-save ang director: kukunin ulit sa susunod na buksan ang notice */
export function resetPrivacyInfo(next?: PrivacyInfo) {
  cached = next ?? null;
}

/** Tinatanggap lang ang tamang hugis (ang sagot ng lumang server ay walang contact dito) */
export function normalizePrivacyInfo(raw: unknown): PrivacyInfo {
  if (!raw || typeof raw !== "object") return PRIVACY_FALLBACK;
  const r = raw as Record<string, unknown>;
  const str = (v: unknown) => (typeof v === "string" && v.trim() ? v.trim() : null);
  let contact: PrivacyContact | null = null;
  if (r.contact && typeof r.contact === "object") {
    const c = r.contact as Record<string, unknown>;
    const email = str(c.email);
    if (email) contact = { name: str(c.name), position: str(c.position), email, phone: str(c.phone) };
  }
  const retention = str(r.retention);
  return {
    contact,
    retention: retention && !/^\[.*\]$/.test(retention) ? retention : DEFAULT_RETENTION,
    version: str(r.version) ?? "",
  };
}

export function usePrivacyInfo(): PrivacyInfo {
  const [info, setInfo] = useState<PrivacyInfo>(cached ?? PRIVACY_FALLBACK);

  useEffect(() => {
    if (cached) return;
    let cancelled = false;
    api
      .get<unknown>("/public/privacy")
      .then((res) => {
        cached = normalizePrivacyInfo(res.data);
        if (!cancelled) setInfo(cached);
      })
      .catch(() => {
        // mananatili ang fallback (contact your coordinator)
      });
    return () => {
      cancelled = true;
    };
  }, []);

  return info;
}

/** Maikling paalala sa tabi ng mga field ng supervisor */
export const SUPERVISOR_PRIVACY_NOTE =
  "These details are used only for OJT coordination and supervision.";

/** Alalahanin sa session na nakilala na ng student ang Privacy Notice */
function privacyKey() {
  return `privacy_ok:${localStorage.getItem("email") ?? ""}`;
}

export function markPrivacyOk() {
  try {
    sessionStorage.setItem(privacyKey(), "1");
  } catch {
    // walang storage: titingnan na lang ulit
  }
}

export function isPrivacyOk() {
  try {
    return sessionStorage.getItem(privacyKey()) === "1";
  } catch {
    return false;
  }
}
