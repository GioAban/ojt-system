import { useState } from "react";
import { FOOTER_ALT, FOOTER_ATTR, FOOTER_EDGE, FOOTER_SRC, NUMBER_GAP, NUMBER_HEIGHT, type FooterBox } from "@/lib/reportFooter";

/**
 * Batch 20: ang footer ng unibersidad sa ibaba ng bawat pahina, at ang "Page N of M" sa itaas nito.
 * Tunay na <img> (hindi CSS background), kaya lumalabas sa print kahit naka-off ang "Background graphics".
 * Nakabase sa ibaba ng pahina, kaya nasa ibaba pa rin kahit humaba ang pahina habang nag-e-edit.
 */
export function ReportFooter({ box, print, pageNumber, pageCount }: {
  box: FooterBox;
  /** print = ang kopyang 3000 px (Print, PDF); kung hindi = ang 1800 px */
  print: boolean;
  /** Wala = walang numero ng pahina */
  pageNumber?: number;
  pageCount?: number;
}) {
  const wanted = print ? FOOTER_SRC.print : FOOTER_SRC.screen;
  // Offline at hindi pa naka-save ang kopyang pang-print: ang pang-screen (laging naka-save). Isang beses lang lilipat.
  const [fallback, setFallback] = useState(false);
  const src = fallback ? FOOTER_SRC.screen : wanted;

  return (
    <>
      {pageNumber !== undefined && pageCount !== undefined && (
        <div
          style={{
            position: "absolute", left: box.left, width: box.width, textAlign: "center", fontSize: 11,
            lineHeight: `${NUMBER_HEIGHT}px`, height: NUMBER_HEIGHT, bottom: FOOTER_EDGE + box.height + NUMBER_GAP,
          }}
        >
          Page {pageNumber} of {pageCount}
        </div>
      )}
      <img
        src={src}
        alt={FOOTER_ALT}
        width={Math.round(box.width)}
        height={Math.round(box.height)}
        draggable={false}
        {...{ [FOOTER_ATTR]: "", ...(print ? { "data-html2canvas-ignore": "true" } : {}) }}
        onError={() => { if (src !== FOOTER_SRC.screen) setFallback(true); }}
        style={{
          position: "absolute", left: box.left, bottom: FOOTER_EDGE, width: box.width, height: box.height,
          objectFit: "contain", display: "block", maxWidth: "none",
        }}
      />
    </>
  );
}
