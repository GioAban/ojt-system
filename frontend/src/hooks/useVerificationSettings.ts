import { useCallback, useEffect, useState } from "react";
import api from "@/lib/api";
import type { VerificationMode } from "@/lib/verification";

/** Batch 22: GET /coordinator/settings/verification */
export interface VerificationSettings {
  mode: VerificationMode;
  waitingEmail: number;
  waitingYou: number;
  /** limited: YES = may babala; NO = maayos; UNKNOWN = hindi masabi */
  mail: { configured: boolean; limited: "YES" | "NO" | "UNKNOWN" };
  changedAt: string | null;
}

export function useVerificationSettings() {
  const [settings, setSettings] = useState<VerificationSettings | null>(null);
  const [error, setError] = useState<unknown>(null);

  const load = useCallback(() => {
    api
      .get<VerificationSettings>("/coordinator/settings/verification")
      .then((res) => {
        setSettings(res.data);
        setError(null);
      })
      .catch((err) => setError(err));
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  return { settings, setSettings, error, reload: load };
}
