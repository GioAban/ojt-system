import type { AccountState } from "@/types/students";

/** Batch 14: teksto ng kalagayan ng account (iisa sa Students, Tracking, Company information at detalye) */
export const ACCOUNT_STATE_LABEL: Record<AccountState, string> = {
  REGISTERED: "Registered",
  NOT_REGISTERED: "Not registered",
  IMPORTED: "Imported, first login pending",
  TEMPORARY: "Temporary password",
  EXPIRED: "Password expired",
  DISABLED: "Disabled",
  VERIFY_EMAIL: "Waiting for email verification",
  AWAITING_APPROVAL: "Waiting for your verification",
};

export const ACCOUNT_STATE_HELP: Record<AccountState, string> = {
  REGISTERED: "Has set up their account and can sign in.",
  NOT_REGISTERED: "No login yet. Use Give login so they can sign in with a temporary password.",
  IMPORTED: "Can sign in with the temporary password (Student ID + initials) and must set up the account first.",
  TEMPORARY: "Their password was reset. They sign in with the temporary password and choose a new one.",
  EXPIRED: "The temporary password expired (30 days). Reset the password to give them a new one.",
  DISABLED: "Can't sign in until you enable the account. Nothing is deleted.",
  VERIFY_EMAIL: "Finished setting up. They open their account with the link we emailed. You can also verify them yourself.",
  AWAITING_APPROVAL: "Finished setting up. They can sign in once you verify them.",
};

/** Batch 22: tapos na ang setup at naghihintay ng verification (hiwalay sa "Not set up yet") */
export function waitingVerification(state: AccountState) {
  return state === "VERIFY_EMAIL" || state === "AWAITING_APPROVAL";
}

/** Batch 16: "Not set up yet" = may pansamantalang password pa (kasama ang expired) */
export function notSetUp(state: AccountState) {
  return state === "IMPORTED" || state === "TEMPORARY" || state === "EXPIRED";
}

/** Ilang araw pa bago mag-expire ang pansamantalang password (0 = ngayon; null = walang petsa) */
export function daysLeft(expiresAt: string | null | undefined, now = Date.now()): number | null {
  if (!expiresAt) return null;
  const t = Date.parse(expiresAt);
  if (Number.isNaN(t)) return null;
  return Math.max(0, Math.ceil((t - now) / 86_400_000));
}

/** Ang dating row na walang accountState: ang may account ay Registered */
export function accountStateOf(row: { accountState?: AccountState | null; registered?: boolean }): AccountState {
  return row.accountState ?? (row.registered ? "REGISTERED" : "NOT_REGISTERED");
}

