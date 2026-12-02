import { extensionOf } from "@/lib/files";

/** Isang file na bubuksan sa FilePreview */
export interface PreviewFile {
  /** Pangalan na ipinapakita (at gamit sa Download) */
  name: string;
  /** API path na kinukuha gamit ang login (blob). Wala kapag link. */
  path?: string;
  /** Link (http/https): binubuksan sa bagong tab, hindi sa preview */
  url?: string | null;
  size?: number | null;
  contentType?: string | null;
}

export type PreviewKind = "image" | "pdf" | "text" | "other";

const IMAGE_EXT = ["png", "jpg", "jpeg", "gif", "webp"];
const TEXT_EXT = ["txt", "csv"];

/** Anong uri ng preview (ayon sa content type mula sa server, o sa extension kapag wala) */
export function previewKind(name: string, type?: string | null): PreviewKind {
  const t = (type ?? "").toLowerCase();
  const ext = extensionOf(name);
  if (t.startsWith("image/") || IMAGE_EXT.includes(ext)) return "image";
  if (t === "application/pdf" || ext === "pdf") return "pdf";
  if (t.startsWith("text/") || TEXT_EXT.includes(ext)) return "text";
  return "other";
}

/** Facebook, Messenger, Instagram, Line, WeChat, TikTok, Android WebView atbp. */
export function isInAppBrowser(ua = typeof navigator === "undefined" ? "" : navigator.userAgent) {
  return /FBAN|FBAV|FB_IAB|FBIOS|Messenger|Instagram|Line\/|MicroMessenger|musical_ly|TikTok|; wv\)|Twitter/i.test(ua);
}

export function isIos(ua = typeof navigator === "undefined" ? "" : navigator.userAgent) {
  if (/iPad|iPhone|iPod/.test(ua)) return true;
  // iPadOS na nagpapanggap na Mac
  return typeof navigator !== "undefined" && navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1;
}

const MODE_KEY = "pdf-preview-mode";

/**
 * Kaya bang ipakita ng browser ang PDF sa loob ng page (iframe)? Hindi sa Android Chrome, iOS at mga in-app browser:
 * doon ay pdf.js (larawan bawat pahina) ang gamit. Puwedeng pilitin para sa pagsusuri: localStorage
 * "pdf-preview-mode" = "fallback" | "inline".
 */
export function inlinePdfSupported(): boolean {
  if (typeof navigator === "undefined") return false;
  try {
    const forced = localStorage.getItem(MODE_KEY);
    if (forced === "fallback") return false;
    if (forced === "inline") return true;
  } catch {
    // walang storage
  }
  if (isInAppBrowser() || isIos()) return false;
  return (navigator as Navigator & { pdfViewerEnabled?: boolean }).pdfViewerEnabled === true;
}

/** Malaking file sa phone: magtatanong muna bago i-load (para hindi maubos ang data) */
export const LARGE_ON_PHONE = 15 * 1024 * 1024;

export function isCoarsePointer() {
  return typeof window !== "undefined" && window.matchMedia?.("(pointer: coarse)").matches === true;
}

/** Ina-download ang blob na nakuha na; sa in-app browser na hindi sumusuporta, binubuksan sa bagong tab */
export function saveBlob(url: string, name: string) {
  if (isInAppBrowser()) {
    window.open(url, "_blank", "noopener");
    return;
  }
  const a = document.createElement("a");
  a.href = url;
  a.download = name;
  document.body.appendChild(a);
  a.click();
  a.remove();
}

export function openBlobInNewTab(url: string) {
  window.open(url, "_blank", "noopener");
}
