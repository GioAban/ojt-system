/**
 * Kailan ipapakita ang "N change(s) … waiting to be sent" sa ConnectionStatus (iisang indicator para sa lahat
 * ng draft at nakapila: comment, weekly report, DTR, report, profile, request, evaluation, upload).
 *
 * Pagpapakita LANG ito: walang binabago sa pag-save sa device, sa pagpapadala, sa pag-ulit o sa iniimbak.
 * Ipinapakita kapag:
 * - offline ang browser (agad), o
 * - may pagbabago na naghihintay nang PENDING_GRACE_MS o higit pa mula nang huling ma-save, o
 * - may pagbabagong hindi naipadala (may naitabing dahilan) at uulitin.
 * Kapag online at naipadala sa loob ng palugit: walang ipinapakita (at walang kislap).
 */

/** Palugit bago ipakita na may naghihintay (online) */
export const PENDING_GRACE_MS = 3000;

export interface PendingLike {
  /** Kailan huling na-save sa device (ms); null = hindi alam (itinuturing na matagal na) */
  updatedAt: number | null;
  /** Hindi naipadala (may dahilan galing sa server o sa pagpapadala) */
  failed?: boolean;
}

/** Lampas na ba sa palugit ang pagbabagong ito? */
export function waitedTooLong(d: PendingLike, now: number): boolean {
  return d.updatedAt === null || now - d.updatedAt >= PENDING_GRACE_MS;
}

/**
 * Ipapakita ba ang abiso na may naghihintay?
 * @param shownNow nakikita na ito ngayon: nananatili hanggang wala nang naghihintay (walang lumabas-nawala-lumabas)
 */
export function showPendingNotice(online: boolean, pending: readonly PendingLike[], now: number, shownNow = false): boolean {
  if (pending.length === 0) return false;
  if (!online || shownNow) return true;
  return pending.some((d) => d.failed || waitedTooLong(d, now));
}

/**
 * Ilang ms pa bago lumampas sa palugit ang pinakamaagang pagbabago (para muling tingnan sa tamang oras;
 * 0 kung lampas na), o null kung walang kailangang hintayin.
 */
export function msUntilNotice(pending: readonly PendingLike[], now: number): number | null {
  let next: number | null = null;
  for (const d of pending) {
    if (d.failed || d.updatedAt === null) continue;
    // Lampas na (hal. luma ang huling pagtingin): 0 = tingnan ulit agad
    const left = Math.max(0, d.updatedAt + PENDING_GRACE_MS - now);
    if (next === null || left < next) next = left;
  }
  return next;
}
