import type { MoaFileItem } from "@/types/company";

/**
 * Mga tuntunin ng signed MOA files (gaya ng server, MoaFilesController). Batch 37: inilipat dito mula sa MoaFilesDialog
 * para magamit din ng MOA files sa Edit company (MoaFilesPanel).
 */
export const ACCEPT = ".pdf,.doc,.docx,.jpg,.jpeg,.png,.gif,.webp";
export const ALLOWED = ["pdf", "doc", "docx", "jpg", "jpeg", "png", "gif", "webp"];
export const MAX_SIZE = 20 * 1024 * 1024;
export const MAX_PER_UPLOAD = 10;
export const MAX_PER_DEPARTMENT = 20;

export interface Picked {
  key: string;
  file: File;
  problem: string | null;
}

export function problemWith(file: File): string | null {
  const ext = file.name.split(".").pop()?.toLowerCase() ?? "";
  if (!ALLOWED.includes(ext))
    return "Only PDF, Word, and image files are allowed.";
  if (file.size === 0) return "The file is empty.";
  if (file.size > MAX_SIZE) return "Larger than 20 MB.";
  return null;
}

export function formatSize(bytes: number) {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`;
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
}

export function typeLabel(file: MoaFileItem) {
  if (file.contentType === "application/pdf") return "PDF";
  if (file.contentType.startsWith("image/")) return "Image";
  return "Word";
}

