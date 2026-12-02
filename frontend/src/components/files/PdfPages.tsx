import { useEffect, useRef, useState } from "react";
import { GlobalWorkerOptions, getDocument, type PDFDocumentProxy } from "pdfjs-dist";
import workerUrl from "pdfjs-dist/build/pdf.worker.min.mjs?url";
import { Skeleton } from "@/components/ui/skeleton";

GlobalWorkerOptions.workerSrc = workerUrl;

/** Hanggang ilang pahina ang ipinapakita (ang iba: Download) */
export const MAX_PAGES = 30;

interface Props {
  /** blob URL ng PDF */
  url: string;
  name: string;
  onError: () => void;
  onPages?: (count: number) => void;
}

/** Isang pahina: ginuguhit lang kapag malapit nang makita (IntersectionObserver) */
function Page({ doc, number, width, name }: { doc: PDFDocumentProxy; number: number; width: number; name: string }) {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const holderRef = useRef<HTMLDivElement>(null);
  const [visible, setVisible] = useState(number <= 2);
  const [ratio, setRatio] = useState(1.414);

  useEffect(() => {
    const el = holderRef.current;
    if (!el || visible) return;
    const io = new IntersectionObserver((entries) => {
      if (entries.some((e) => e.isIntersecting)) {
        setVisible(true);
        io.disconnect();
      }
    }, { rootMargin: "400px" });
    io.observe(el);
    return () => io.disconnect();
  }, [visible]);

  useEffect(() => {
    if (!visible || width <= 0) return;
    let cancelled = false;
    let task: { cancel: () => void } | null = null;
    void doc.getPage(number).then((page) => {
      if (cancelled || !canvasRef.current) return;
      const base = page.getViewport({ scale: 1 });
      setRatio(base.height / base.width);
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const viewport = page.getViewport({ scale: (width / base.width) * dpr });
      const canvas = canvasRef.current;
      canvas.width = Math.floor(viewport.width);
      canvas.height = Math.floor(viewport.height);
      const render = page.render({ canvas, viewport });
      task = render;
      render.promise.catch(() => undefined);
    });
    return () => {
      cancelled = true;
      task?.cancel();
    };
  }, [doc, number, visible, width]);

  return (
    <div ref={holderRef} className="w-full overflow-hidden rounded-md border bg-white shadow-sm" style={{ aspectRatio: `1 / ${ratio}` }}>
      <canvas ref={canvasRef} className="block h-full w-full" role="img" aria-label={`${name}, page ${number}`} />
    </div>
  );
}

/**
 * PDF bilang larawan bawat pahina (pdf.js), para sa browser na hindi kayang ipakita ang PDF sa page
 * (Android Chrome, iOS, Messenger at iba pang in-app browser). Lazy-loaded; hindi kasama sa offline precache.
 */
export default function PdfPages({ url, name, onError, onPages }: Props) {
  const [doc, setDoc] = useState<PDFDocumentProxy | null>(null);
  const [width, setWidth] = useState(0);
  const holderRef = useRef<HTMLDivElement>(null);
  const errorRef = useRef(onError);
  const pagesRef = useRef(onPages);
  useEffect(() => {
    errorRef.current = onError;
    pagesRef.current = onPages;
  });

  useEffect(() => {
    const task = getDocument({ url });
    let cancelled = false;
    task.promise
      .then((d) => {
        if (cancelled) return;
        setDoc(d);
        pagesRef.current?.(d.numPages);
      })
      .catch((err: unknown) => {
        // Ang sinadyang pagtigil (nagsara o nagpalit ng file) ay hindi pagkabigo
        if (cancelled) return;
        // Para makita sa console kung bakit hindi nabasa (hal. sirang PDF o lumang browser)
        console.warn("PDF preview failed", err);
        errorRef.current();
      });
    return () => {
      cancelled = true;
      void task.destroy();
    };
  }, [url]);

  useEffect(() => {
    const el = holderRef.current;
    if (!el) return;
    const ro = new ResizeObserver(() => setWidth(el.clientWidth));
    ro.observe(el);
    return () => ro.disconnect();
  }, []);

  const count = doc ? Math.min(doc.numPages, MAX_PAGES) : 0;
  return (
    <div ref={holderRef} className="flex w-full flex-col gap-3">
      {!doc && <Skeleton className="aspect-[1/1.414] w-full" />}
      {doc && Array.from({ length: count }, (_, i) => <Page key={i} doc={doc} number={i + 1} width={width} name={name} />)}
      {doc && doc.numPages > MAX_PAGES && (
        <p className="rounded-lg border border-dashed px-3 py-3 text-center text-sm text-muted-foreground">
          Showing the first {MAX_PAGES} of {doc.numPages} pages. Download the file to see all of them.
        </p>
      )}
    </div>
  );
}
