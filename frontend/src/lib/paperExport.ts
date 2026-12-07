// Laki ng papel, margin at font ng mga report, at ang pag-print / pag-save bilang PDF.
// Sa 96 dpi ang px; sa mm ang laki para sa PDF.

import { toast } from "sonner";
import type { FontSize, Margins, Orientation, PaperKind } from "@/types/reports";

export const PAPERS: Record<PaperKind, {
  short: number; long: number; shortMm: number; longMm: number; cssShort: string; cssLong: string; label: string;
}> = {
  long: { short: 816, long: 1248, shortMm: 215.9, longMm: 330.2, cssShort: "8.5in", cssLong: "13in", label: "Long bond (8.5 x 13 in)" },
  a4: { short: 794, long: 1123, shortMm: 210, longMm: 297, cssShort: "210mm", cssLong: "297mm", label: "A4 (210 x 297 mm)" },
};

export function paperSize(orientation: Orientation, paper: PaperKind = "long") {
  const p = PAPERS[paper];
  return orientation === "portrait"
    ? { width: p.short, height: p.long }
    : { width: p.long, height: p.short };
}

/** Sa px. Ang itaas ay may puwang para sa letterhead (umuulit sa bawat pahina, gaya ng header sa Word). */
export const MARGINS: Record<Margins, { top: number; right: number; bottom: number; left: number; label: string }> = {
  narrow: { top: 124, right: 48, bottom: 48, left: 48, label: "Narrow (0.5 in)" },
  // Kapareho ng template: 1 in sa kaliwa, 1.13 in sa kanan, 1 in sa ibaba
  normal: { top: 128, right: 108, bottom: 96, left: 96, label: "Normal (as in the template)" },
  wide: { top: 140, right: 120, bottom: 120, left: 120, label: "Wide (1.25 in)" },
};

export const FONT_PX: Record<FontSize, { px: number; label: string }> = {
  small: { px: 13.33, label: "Small (10 pt)" },
  normal: { px: 14.67, label: "Normal (11 pt)" },
  large: { px: 16, label: "Large (12 pt)" },
};

export const PRINT_ROOT_ID = "report-print-root";
export const PAGE_CLASS = "rp-page";
/**
 * Batch 20: <img> na hindi kinukunan ng html2canvas sa PDF; idinidikit ito ng jsPDF sa eksaktong puwesto at buong
 * linaw (ang footer ng unibersidad sa mga report)
 */
export const PDF_OVERLAY_ATTR = "data-report-footer";

/** CSS para sa pag-print: ang print root lang ang lalabas, tamang laki ng papel, isang pahina bawat .rp-page */
export function printCss(orientation: Orientation, paper: PaperKind = "long") {
  const p = PAPERS[paper];
  const size = orientation === "portrait" ? `${p.cssShort} ${p.cssLong}` : `${p.cssLong} ${p.cssShort}`;
  return `
    @media print {
      @page { size: ${size}; margin: 0; }
      body > *:not(#${PRINT_ROOT_ID}) { display: none !important; }
      #${PRINT_ROOT_ID} { position: static !important; left: 0 !important; display: block !important; }
      #${PRINT_ROOT_ID} .${PAGE_CLASS} { break-after: page; box-shadow: none !important; margin: 0 !important; }
      #${PRINT_ROOT_ID} .${PAGE_CLASS}:last-child { break-after: auto; }
    }
  `;
}

// ---------------------------------------------------------------------------
// PDF: iisang paraan para sa weekly report, DTR at mga report ng coordinator.
// ---------------------------------------------------------------------------

/**
 * Hindi ma-load ang html2canvas o jsPDF (hiwalay na file ang mga ito, nilo-load lang kapag kailangan).
 * Karaniwang dahilan: lumang tab pagkatapos ng deploy (wala na ang lumang file), o offline.
 */
export class PdfLibraryError extends Error {
  constructor(cause: unknown) {
    super("The PDF library couldn't be loaded.", { cause });
    this.name = "PdfLibraryError";
  }
}

type PdfLibs = {
  html2canvas: typeof import("html2canvas-pro").default;
  jsPDF: typeof import("jspdf").jsPDF;
};

let libsPromise: Promise<PdfLibs> | null = null;

/** Isang beses lang nilo-load; kapag pumalya, susubukan ulit sa susunod na tawag */
export function loadPdfLibs(): Promise<PdfLibs> {
  if (!libsPromise) {
    libsPromise = Promise.all([import("html2canvas-pro"), import("jspdf")])
      .then(([h, j]) => ({ html2canvas: h.default, jsPDF: j.jsPDF }))
      .catch((err: unknown) => {
        libsPromise = null;
        throw new PdfLibraryError(err);
      });
  }
  return libsPromise;
}

/**
 * Nilo-load nang maaga (habang bukas ang editor o preview), para gumana pa rin ang Download PDF
 * kahit may bagong deploy o mawala ang koneksyon pagkatapos.
 */
export function preloadPdfLibs() {
  void loadPdfLibs().catch(() => undefined);
}

export interface PdfPageSpec {
  /** id ng elementong naglalaman ng mga pahina (nasa labas ng screen) */
  rootId: string;
  /** class ng bawat pahina, walang tuldok */
  pageClass: string;
  widthMm: number;
  heightMm: number;
  orientation: "portrait" | "landscape";
  /** page = punuin ang buong pahina; contain = sakto sa lapad, paliitin kapag sobra ang haba */
  fit: "page" | "contain";
}

/**
 * Batch 20: hinihintay na ma-load ang mga larawan sa mga pahina (hal. footer ng unibersidad) bago mag-print o
 * gumawa ng PDF, hanggang `ms`. Dalawang ikot: kapag pumalya ang kopyang pang-print, lilipat ito sa pang-screen.
 */
export async function waitForImages(root: ParentNode, ms = 5000) {
  const deadline = Date.now() + ms;
  for (let round = 0; round < 2; round++) {
    const imgs = Array.from(root.querySelectorAll("img")).filter((img) => !(img.complete && img.naturalWidth > 0));
    if (imgs.length === 0) return;
    const left = deadline - Date.now();
    if (left <= 0) return;
    await Promise.race([
      Promise.all(imgs.map((img) => img.decode().catch(() => undefined))),
      new Promise((r) => window.setTimeout(r, left)),
    ]);
    // Bigyan ng pagkakataon ang React na palitan ang src (fallback) bago ang susunod na ikot
    await new Promise((r) => window.setTimeout(r, 50));
  }
}

/** Mga byte ng larawan para idikit sa PDF nang hindi muling ine-encode; kapag hindi makuha, mula sa mismong <img> */
async function imageData(img: HTMLImageElement, cache: Map<string, Uint8Array | string>) {
  const src = img.currentSrc || img.src;
  const hit = cache.get(src);
  if (hit) return hit;
  let data: Uint8Array | string;
  try {
    const res = await fetch(src);
    if (!res.ok) throw new Error(String(res.status));
    data = new Uint8Array(await res.arrayBuffer());
  } catch {
    const c = document.createElement("canvas");
    c.width = img.naturalWidth;
    c.height = img.naturalHeight;
    const g = c.getContext("2d")!;
    g.fillStyle = "#fff";
    g.fillRect(0, 0, c.width, c.height);
    g.drawImage(img, 0, 0);
    data = c.toDataURL("image/jpeg", 0.9);
  }
  cache.set(src, data);
  return data;
}

/** Ginagawang PDF (Blob) ang mga pahina: isang larawan bawat pahina */
export async function pagesToPdfBlob(spec: PdfPageSpec): Promise<Blob> {
  const root = document.getElementById(spec.rootId);
  if (!root) throw new Error(`Print root #${spec.rootId} not found`);
  const pages = Array.from(root.querySelectorAll<HTMLElement>(`.${spec.pageClass}`));
  if (pages.length === 0) throw new Error("There are no pages to export");
  await waitForImages(root);
  const overlayCache = new Map<string, Uint8Array | string>();

  const { html2canvas, jsPDF } = await loadPdfLibs();
  const { widthMm: pageW, heightMm: pageH, orientation } = spec;
  const format: [number, number] = [Math.min(pageW, pageH), Math.max(pageW, pageH)];
  const pdf = new jsPDF({ unit: "mm", format, orientation });

  for (let i = 0; i < pages.length; i++) {
    const canvas = await html2canvas(pages[i], {
      scale: 2, backgroundColor: "#ffffff", useCORS: true,
      onclone: (doc) => {
        // Nasa labas ng screen ang orihinal; sa kopya, ibalik sa normal na puwesto
        const el = doc.getElementById(spec.rootId);
        if (el) { el.style.position = "static"; el.style.left = "0"; el.style.top = "0"; el.style.transform = "none"; }
      },
    });
    if (i > 0) pdf.addPage(format, orientation);
    const image = canvas.toDataURL("image/jpeg", 0.92);
    if (spec.fit === "page") {
      pdf.addImage(image, "JPEG", 0, 0, pageW, pageH);
      // Batch 20: ang footer (hindi kinunan ng html2canvas) ay idinidikit sa eksaktong puwesto, buong linaw, iisang kopya
      const box = pages[i].getBoundingClientRect();
      const sx = pageW / box.width;
      const sy = pageH / box.height;
      for (const img of Array.from(pages[i].querySelectorAll<HTMLImageElement>(`img[${PDF_OVERLAY_ATTR}]`))) {
        if (!img.complete || img.naturalWidth === 0) continue;
        const r = img.getBoundingClientRect();
        const data = await imageData(img, overlayCache);
        const alias = `footer:${img.currentSrc || img.src}`;
        pdf.addImage(data, "JPEG", (r.left - box.left) * sx, (r.top - box.top) * sy, r.width * sx, r.height * sy, alias, "NONE");
      }
    } else {
      let w = pageW;
      let h = (canvas.height * pageW) / canvas.width;
      if (h > pageH) { w = (pageW * pageH) / h; h = pageH; } // paliitin kung sobra ang haba
      pdf.addImage(image, "JPEG", (pageW - w) / 2, 0, w, h);
    }
  }
  return pdf.output("blob");
}

/** iPhone/iPad na naka-install sa home screen: hindi gumagana roon ang karaniwang download */
function isIosStandalone() {
  const ios = /iPad|iPhone|iPod/.test(navigator.userAgent)
    || (navigator.userAgent.includes("Macintosh") && navigator.maxTouchPoints > 1);
  const standalone = (navigator as Navigator & { standalone?: boolean }).standalone === true
    || window.matchMedia?.("(display-mode: standalone)").matches;
  return ios && standalone;
}

/** Browser sa loob ng app (Messenger, Facebook, Instagram, LINE, WeChat, Android WebView): madalas harangin ang download */
function isInAppBrowser() {
  return /FBAN|FBAV|FB_IAB|FBIOS|Messenger|Instagram|Line\/|MicroMessenger|; wv\)/i.test(navigator.userAgent);
}

export type SaveResult = "downloaded" | "offered";

/** Bubuksan ang PDF sa bagong tab (para sa browser na hindi makapag-download) */
function openPdfInNewTab(url: string) {
  const win = window.open(url, "_blank");
  // Hinarang ang bagong tab: buksan na lang dito (naka-save sa device ang draft, kaya walang mawawala)
  if (!win) window.location.assign(url);
}

/**
 * Sine-save ang PDF. Karaniwang browser: download.
 * Sa iPhone home-screen app at sa browser ng ibang app (Messenger, Facebook): "Save PDF" na button.
 * Kailangang pindutin ito ng user, dahil ang share menu at bagong tab ay pinapayagan lang kasunod ng pindot
 * (lumipas na ang unang pindot habang ginagawa ang PDF). Share menu kung kaya, kung hindi ay bagong tab.
 */
export async function savePdfBlob(blob: Blob, fileName: string): Promise<SaveResult> {
  if (isIosStandalone() || isInAppBrowser()) {
    const file = new File([blob], fileName, { type: "application/pdf" });
    const url = URL.createObjectURL(blob);
    window.setTimeout(() => URL.revokeObjectURL(url), 10 * 60_000);
    toast.success("Your PDF is ready.", {
      description: "Tap Save PDF to share it or open it in a new tab.",
      duration: 60_000,
      action: {
        label: "Save PDF",
        onClick: () => {
          const nav = navigator as Navigator & { canShare?: (data: ShareData) => boolean };
          if (nav.canShare?.({ files: [file] })) {
            navigator.share({ files: [file], title: fileName }).catch((err: unknown) => {
              // Kinansela ng user: walang gagawin. Ibang error: buksan sa bagong tab.
              if (!(err instanceof DOMException && err.name === "AbortError")) openPdfInNewTab(url);
            });
          } else {
            openPdfInNewTab(url);
          }
        },
      },
    });
    return "offered";
  }

  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = fileName;
  a.rel = "noopener";
  document.body.appendChild(a);
  a.click();
  a.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 60_000);
  return "downloaded";
}

/** Gawin at i-save ang PDF */
export async function downloadPagesPdf(spec: PdfPageSpec, fileName: string): Promise<SaveResult> {
  const blob = await pagesToPdfBlob(spec);
  return savePdfBlob(blob, fileName);
}

/** Malinaw na mensahe kapag pumalya ang PDF (lumang tab, offline, o iba pa) */
export function showPdfError(err: unknown, what: string) {
  console.error(`${what} PDF failed`, err);
  if (err instanceof PdfLibraryError) {
    if (!navigator.onLine) {
      toast.error("You're offline. Open this page once while online, then try again. You can also use Print and choose Save as PDF.");
      return;
    }
    toast.error("A new version is available. Reload the page, then try again.", {
      duration: Infinity,
      action: { label: "Reload", onClick: () => window.location.reload() },
    });
    return;
  }
  toast.error("Couldn't create the PDF. Try again, or use Print and choose Save as PDF.");
}

/** Mga report ng coordinator (Annual, HTE, mga listahan) */
export async function pagesToPdf(orientation: Orientation, fileName: string, paper: PaperKind = "long") {
  const p = PAPERS[paper];
  return downloadPagesPdf({
    rootId: PRINT_ROOT_ID,
    pageClass: PAGE_CLASS,
    widthMm: orientation === "portrait" ? p.shortMm : p.longMm,
    heightMm: orientation === "portrait" ? p.longMm : p.shortMm,
    orientation,
    fit: "page",
  }, fileName);
}
