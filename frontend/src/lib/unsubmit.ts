import axios from "axios";

/**
 * Batch 30: pagbawi (unsubmit) ng naipasa, kasama ang Checked na. Iisang pinagmulan ng mga salita sa student at sa
 * coordinator, para pareho ang nakikita at ang sinusuri ng test.
 */

/** Pareho sa server (StudentWorkService.UNSUBMIT_OFF_MESSAGE) */
export const UNSUBMIT_OFF_TEXT = "Your coordinator turned this off. Ask them to return it to you.";

export const UNSUBMIT_TITLE = "Take this back?";

/** Ang paliwanag sa confirm dialog; mas mahaba kapag Checked na (at kapag DTR, ang oras) */
export function unsubmitDescription(wasChecked: boolean, isDtr: boolean): string {
  const base = "You can submit it again.";
  if (!wasChecked) return `${base} It goes back to Not submitted so you can change it.`;
  const hours = isDtr ? " Its hours won't count until it's checked again." : "";
  return `${base} Your coordinator already checked this. It will need to be checked again.${hours}`;
}

export const UNSUBMITTED_TOAST = "Unsubmitted. You can edit your work again.";

/** Ang paliwanag sa Turn in na confirm dialog */
export function turnInDescription(canTakeBack: boolean): string {
  return canTakeBack
    ? "Your coordinator will be able to check it. You can unsubmit it later if you need to change something."
    : "Your coordinator will be able to check it. Your coordinator doesn't allow taking it back, so check it first.";
}

/** Ang paalala sa Checked na gawain */
export function checkedNote(canUnsubmit: boolean): string {
  return canUnsubmit
    ? "Your coordinator checked this. If you need to change it, unsubmit it first. It will need to be checked again."
    : "Your coordinator checked this. It's now locked and can't be changed.";
}

/** Ang paalala sa naipasang gawain (For Checking) */
export function turnedInNote(canUnsubmit: boolean): string {
  return canUnsubmit
    ? "Turned in. Waiting for your coordinator to check it. Unsubmit if you need to change something."
    : "Turned in. Waiting for your coordinator to check it.";
}

/** Ipinapakita ang Unsubmit (aktibo o naka-disable na may dahilan) */
export function unsubmitButton(d: { canUnsubmit: boolean; unsubmitBlocked?: string | null }): {
  show: boolean;
  disabled: boolean;
  reason: string | null;
} {
  if (d.canUnsubmit) return { show: true, disabled: false, reason: null };
  if (d.unsubmitBlocked) return { show: true, disabled: true, reason: d.unsubmitBlocked };
  return { show: false, disabled: true, reason: null };
}

/** "Mar 5, 2:02 PM" */
export function historyTime(at: string | null): string {
  if (!at) return "";
  const d = new Date(at);
  if (Number.isNaN(d.getTime())) return "";
  return d.toLocaleString("en-US", { month: "short", day: "numeric", hour: "numeric", minute: "2-digit" });
}

/** Sabay na nabago ng student at coordinator (409 STATUS_CHANGED): kailangang i-reload */
export function isStatusChanged(err: unknown): boolean {
  if (!axios.isAxiosError(err) || err.response?.status !== 409) return false;
  const data = err.response.data as { code?: unknown } | undefined;
  return !!data && typeof data === "object" && data.code === "STATUS_CHANGED";
}
