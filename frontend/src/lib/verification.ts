import type { AccountState, VerificationStatus } from "@/types/students";

/**
 * Batch 22: pag-verify ng account pagkatapos ng unang setup (na-import na student lang). Iisang setting kada
 * coordinator: EMAIL (default) o MANUAL. Mga purong function dito (may Vitest).
 */
export type VerificationMode = "EMAIL" | "MANUAL";

/** Sagot ng login o setup kapag naghihintay ang student (walang session) */
export interface WaitingResponse {
  waiting: true;
  waitingToken: string;
  mode: VerificationMode;
  /** naka-mask (j***@gmail.com) */
  email: string;
  firstName: string;
  linkSent?: boolean;
}

export function isWaitingResponse(data: unknown): data is WaitingResponse {
  if (typeof data !== "object" || data === null) return false;
  const d = data as Partial<WaitingResponse>;
  return d.waiting === true && typeof d.waitingToken === "string" && d.waitingToken.length > 0;
}

/** Ano ang ibinalik ng login/setup: session, setup page, o screen ng paghihintay */
export function loginOutcome(data: unknown): "waiting" | "setup" | "session" | "unknown" {
  if (isWaitingResponse(data)) return "waiting";
  if (typeof data === "object" && data !== null) {
    const d = data as { setup?: unknown; setupToken?: unknown; token?: unknown };
    if (d.setup === true && typeof d.setupToken === "string") return "setup";
    if (typeof d.token === "string" && d.token) return "session";
  }
  return "unknown";
}

/** Ang screen ng naghihintay (GET /auth/student/waiting) */
export interface WaitingInfo {
  mode: VerificationMode;
  email: string;
  firstName: string;
  coordinatorName: string | null;
  linkSentAt: string | null;
  nextResendAt: string | null;
  linkProblem: "NOT_SENT" | "NOT_ME" | null;
  sandboxNote: boolean;
}

/** Ilang segundo pa bago puwedeng "Send a new link" (0 = ngayon na) */
export function resendSecondsLeft(nextResendAt: string | null | undefined, now = Date.now()): number {
  if (!nextResendAt) return 0;
  const t = Date.parse(nextResendAt);
  if (Number.isNaN(t)) return 0;
  return Math.max(0, Math.ceil((t - now) / 1000));
}

/** j***@gmail.com (kapareho ng MailService.mask sa backend) */
export function maskEmail(email: string | null | undefined): string {
  if (!email) return "";
  const at = email.indexOf("@");
  if (at <= 0) return "***";
  return email.charAt(0) + "***" + email.slice(at);
}

export const VERIFICATION_LABEL: Record<VerificationStatus, string> = {
  WAITING_EMAIL: "Waiting: email",
  WAITING_YOU: "Waiting: you",
  VERIFIED: "Verified",
};

/** Mga filter ng Account sa Students list */
export function matchesWaiting(filter: "waiting" | "waitingemail" | "waitingyou", state: AccountState): boolean {
  if (filter === "waitingemail") return state === "VERIFY_EMAIL";
  if (filter === "waitingyou") return state === "AWAITING_APPROVAL";
  return state === "VERIFY_EMAIL" || state === "AWAITING_APPROVAL";
}

function plural(n: number, one: string, many: string) {
  return n === 1 ? one : many;
}

/** "DELA CRUZ, JUAN; REYES, ANA; SANTOS, MIA and 4 more" */
export function someNames(names: string[], shown = 3): string {
  const list = names.filter(Boolean);
  if (list.length <= shown) return list.join("; ");
  return `${list.slice(0, shown).join("; ")} and ${list.length - shown} more`;
}

/** Ang laman ng confirmation ng Verify (isa o marami) */
export function verifyConfirmText(names: string[], skipped: number) {
  const n = names.length;
  return {
    title: n === 1 ? `Verify ${names[0]}?` : `Verify ${n} students?`,
    names: n === 1 ? "" : someNames(names),
    body: `${n === 1 ? "They" : "They"} can sign in right away. ${plural(n, "Their email stays", "Their emails stay")} unconfirmed `
      + `(they can confirm ${plural(n, "it", "them")} in their Profile). To undo, reset the password or disable the account.`,
    skipped: skipped > 0
      ? `${skipped} selected student${plural(skipped, " isn't", "s aren't")} waiting and will be skipped.`
      : "",
    action: n === 1 ? "Verify" : `Verify ${n}`,
  };
}

/** Ang laman ng dialog kapag pinalitan ang setting */
export function switchDialogText(to: VerificationMode, waiting: number) {
  if (to === "MANUAL") {
    return {
      title: "Verify your students yourself?",
      body: `No email will be sent, and links already sent stop working. `
        + (waiting > 0
          ? `${waiting} student${plural(waiting, " waiting for their email", "s waiting for their email")} will wait for you instead. `
          : "")
        + "Nobody is verified automatically.",
      sendLinksLabel: "",
      action: "Verify them myself",
    };
  }
  return {
    title: "Switch to email verification?",
    body: "Students will verify with a link sent to their email. "
      + (waiting > 0 ? `${waiting} student${plural(waiting, " waiting for you", "s waiting for you")} will wait for their link instead. ` : "")
      + "You can still verify anyone yourself.",
    sendLinksLabel: waiting > 0 ? `Send the link to ${plural(waiting, "this student", `these ${waiting} students`)} now (up to 5 per email per day)` : "",
    action: "Use email links",
  };
}

/** Toast pagkatapos lumipat */
export function switchDoneText(r: { mode: VerificationMode; moved: number; linksSent: number; linksNotSent: number }) {
  if (r.mode === "MANUAL") {
    return r.moved > 0
      ? `You now verify students yourself. ${r.moved} ${plural(r.moved, "is", "are")} waiting for you.`
      : "You now verify students yourself. No email links will be sent.";
  }
  if (r.linksSent + r.linksNotSent === 0) return "Students now verify by email.";
  return `Students now verify by email. Sent ${r.linksSent} link${plural(r.linksSent, "", "s")}; `
    + `${r.linksNotSent} couldn't be sent.`;
}

/** Mga resulta ng link (check at confirm) */
export type LinkState = "VALID" | "EXPIRED" | "USED" | "CLOSED" | "INVALID" | "ALREADY_VERIFIED" | "VERIFIED" | "REPORTED";

export function linkStateText(state: LinkState): { title: string; text: string; signIn: boolean } {
  switch (state) {
    case "VERIFIED":
      return { title: "Your account is ready", text: "You can now sign in with your Student ID or email and the password you chose.", signIn: true };
    case "ALREADY_VERIFIED":
      return { title: "Your account is already verified", text: "You can sign in with your Student ID or email and your password.", signIn: true };
    case "EXPIRED":
      return { title: "This link expired", text: "Sign in and press \"Send a new link\", or ask your coordinator to verify you.", signIn: true };
    case "USED":
      return { title: "This link was already used", text: "Try signing in. If it doesn't work, ask your coordinator.", signIn: true };
    case "CLOSED":
      return { title: "This link no longer works", text: "A newer link may have been sent, or your coordinator is verifying you. Sign in to see what to do next.", signIn: true };
    case "REPORTED":
      return { title: "Thanks for telling us", text: "We told the coordinator. Nothing was changed, and this link no longer works.", signIn: false };
    case "INVALID":
    default:
      return { title: "This link doesn't work", text: "Check that you opened the whole link from the email, or sign in and ask for a new one.", signIn: true };
  }
}
