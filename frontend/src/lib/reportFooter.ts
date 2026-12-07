// Batch 20: ang footer ng unibersidad (hanay ng mga logo) sa ibaba ng BAWAT pahina ng mga report ng coordinator.
// Iisang pinanggagalingan ng sukat para sa screen, print, PDF at Excel. Sa px (96 dpi) ang sukat ng pahina.

import { MARGINS, PAPERS, PDF_OVERLAY_ATTR, paperSize } from "@/lib/paperExport";
import type { PageSettings } from "@/types/reports";

/** Ang orihinal na larawan (frontend/assets-src/report-footer.jpg): 8000 x 387 px. Hindi ito ipinapadala sa browser. */
export const FOOTER_SOURCE = { width: 8000, height: 387 } as const;
/** Lapad ÷ taas; ang taas ng footer ay laging kinukuwenta mula rito (hindi hinahatak, hindi pinuputol) */
export const FOOTER_ASPECT = FOOTER_SOURCE.width / FOOTER_SOURCE.height;

/** Ang maliliit na kopya (gawa ng reference/tools/make-report-footer.mjs) */
export const FOOTER_SRC = {
  /** 1800 px: editor at preview; ito lang ang naka-save para sa offline */
  screen: "/logos/report-footer-screen.jpg",
  /** 3000 px: print, PDF at Excel */
  print: "/logos/report-footer-print.jpg",
} as const;

export const FOOTER_ALT = "Urdaneta City University: rankings and memberships";

/** Tanda ng footer na <img>: sa PDF, hindi ito kinukunan ng html2canvas; idinidikit ito ng jsPDF sa buong linaw */
export const FOOTER_ATTR = PDF_OVERLAY_ATTR;

/** 0.3 in mula sa gilid ng papel (lampas sa hindi naiimprentahang bahagi ng karaniwang printer) */
export const FOOTER_EDGE = 29;
/** Ang "Page N of M" sa itaas ng larawan */
export const NUMBER_HEIGHT = 14;
export const NUMBER_GAP = 4;
/** Puwang sa pagitan ng laman at ng footer */
export const BODY_GAP = 8;

export type FooterSettings = Pick<PageSettings, "orientation" | "paper" | "margins" | "pageNumbers">;

export interface FooterBox {
  pageWidth: number;
  pageHeight: number;
  /** Kaliwa ng larawan (= kaliwang margin) */
  left: number;
  /** Lapad ng larawan (= lapad sa pagitan ng mga margin) */
  width: number;
  /** Taas ng larawan = lapad ÷ FOOTER_ASPECT */
  height: number;
  /** Itaas ng larawan mula sa itaas ng pahina */
  top: number;
  /** Itaas ng "Page N of M"; null kapag naka-off */
  numberTop: number | null;
  /** Ang tunay na margin sa ibaba ng laman: ang napili, o mas malaki kapag kailangan ng footer */
  bottomMargin: number;
}

export function footerBox(s: FooterSettings): FooterBox {
  const { width: pageWidth, height: pageHeight } = paperSize(s.orientation, s.paper);
  const m = MARGINS[s.margins];
  const width = pageWidth - m.left - m.right;
  const height = width / FOOTER_ASPECT;
  const top = pageHeight - FOOTER_EDGE - height;
  const numberTop = s.pageNumbers ? top - NUMBER_GAP - NUMBER_HEIGHT : null;
  const needed = pageHeight - (numberTop ?? top) + BODY_GAP;
  return { pageWidth, pageHeight, left: m.left, width, height, top, numberTop, bottomMargin: Math.max(m.bottom, needed) };
}

/** Lapad ng papel sa pulgada (para sa Excel) */
export function paperInches(s: Pick<PageSettings, "orientation" | "paper">) {
  const p = PAPERS[s.paper];
  const short = p.shortMm / 25.4;
  const long = p.longMm / 25.4;
  return s.orientation === "portrait" ? { width: short, height: long } : { width: long, height: short };
}
