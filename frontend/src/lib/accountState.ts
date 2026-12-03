import type { AccountState } from "@/types/students";

/** Batch 14: teksto ng kalagayan ng account (iisa sa Students, Tracking, Company information at detalye) */
export const ACCOUNT_STATE_LABEL: Record<AccountState, string> = {
  REGISTERED: "Registered",
  PENDING: "Registration pending",
  NOT_REGISTERED: "Not registered",
};

export const ACCOUNT_STATE_HELP: Record<AccountState, string> = {
  REGISTERED: "Has an account and can sign in.",
  PENDING: "Registered through your link with this Student ID. Confirm it in Registrations to link it to this record.",
  NOT_REGISTERED: "Added by you. No account yet, so they can't sign in until they register with your link.",
};

/** Ang dating row na walang accountState: ang may account ay Registered */
export function accountStateOf(row: { accountState?: AccountState | null; registered?: boolean }): AccountState {
  return row.accountState ?? (row.registered ? "REGISTERED" : "NOT_REGISTERED");
}

