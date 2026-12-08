/**
 * Batch 24: ang naka-archive na semester ay read-only. Ang mga salitang nakikita ng tao at ang maliit na tuntunin
 * (iisang lugar para sa banner, tooltip, switcher at mga draft).
 */
import type { Semester } from "@/types/semester";

export const ARCHIVED_CODE = "SEMESTER_ARCHIVED";
export const ARCHIVED_TITLE = "This semester is archived.";
export const ARCHIVED_COORDINATOR = "You can view and export its records, but you can't change them.";
export const ARCHIVED_STUDENT = "You can view and download your records, but you can't change them.";
export const ARCHIVED_TOOLTIP = "This semester is archived";
export const ARCHIVED_DRAFT = "This semester was archived; this draft can't be sent.";

export interface SwitcherOption {
  id: number;
  label: string;
}

/** Ang mga pagpipilian: active muna (may "(default)"), tapos ang naka-archive na may "(archived)" */
export function switcherGroups(active: Semester[], archived: Semester[]) {
  return {
    active: active.map((s) => ({ id: s.id, label: s.semester + (s.isDefault ? " (default)" : "") })),
    archived: archived.map((s) => ({ id: s.id, label: `${s.semester} (archived)` })),
  };
}

/** Ang sagot ng server ay ang 409 ng naka-archive na semester (hindi na dapat ulitin) */
export function isArchivedError(err: unknown): boolean {
  const res = (err as { response?: { status?: number; data?: unknown } } | null)?.response;
  if (!res || res.status !== 409) return false;
  const data = res.data;
  if (data && typeof data === "object") return (data as { code?: unknown }).code === ARCHIVED_CODE;
  if (typeof data === "string") return data.includes(ARCHIVED_CODE);
  return false;
}
