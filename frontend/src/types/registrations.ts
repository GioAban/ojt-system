import type { RegistrationRow } from "@/types/students";

/** Mga grupo ng Registrations tab (pareho sa backend) */
export type RegistrationGroup = "EMAIL" | "APPROVAL" | "CREATED" | "CLOSED";

/** Row na may tala ng mano-manong verify ng coordinator */
export type RegistrationPageRow = RegistrationRow & {
  /** Kailan vine-verify ng coordinator ang email nang mano-mano; null = hindi */
  manuallyVerifiedAt?: string | null;
  /** GOOGLE = "Continue with Google" (verified na ng Google ang email; walang link at walang Verify manually) */
  provider?: "PASSWORD" | "GOOGLE";
};

/** GET /registrations/page */
export interface RegistrationPage {
  items: RegistrationPageRow[];
  total: number;
  page: number;
  size: number;
  counts: Record<RegistrationGroup, number>;
}

/** Resulta ng isang id sa bulk */
export interface BulkItem {
  id: number | null;
  name: string | null;
  ok: boolean;
  status: string | null;
  reason: string | null;
  /** Para sa mano-manong verify: naipadala ba ang "account ready" na email (null = walang email) */
  emailSent: boolean | null;
}

export interface BulkItemsResult {
  done: number;
  skipped: number;
  problems: string[];
  results: BulkItem[];
  emailsNotSent: number;
}

/** POST /registrations/{id}/verify-email */
export interface ManualVerifyResult {
  row: RegistrationPageRow | null;
  result: "created" | "awaiting_approval" | "taken" | string;
  emailSent: boolean | null;
  message: string;
}
