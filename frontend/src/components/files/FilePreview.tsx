import { Suspense, lazy, useEffect, useState, type ReactNode } from "react";
import {
  AlertTriangle,
  Download,
  ExternalLink,
  File as FileIcon,
  FileText,
  Image as ImageIcon,
  Link2,
  RefreshCw,
  WifiOff,
} from "lucide-react";
import { formatFileSize, openExternalLink } from "@/lib/files";
import {
  LARGE_ON_PHONE,
  inlinePdfSupported,
  isCoarsePointer,
  openBlobInNewTab,
  previewKind,
  saveBlob,
  type PreviewFile,
} from "@/lib/filePreview";
import { shownFileName } from "@/lib/fileNames";
import { notify } from "@/lib/notify";
import { cn } from "@/lib/utils";
import { useFileBlob } from "@/hooks/useFileBlob";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Skeleton } from "@/components/ui/skeleton";

const PdfPages = lazy(() => import("@/components/files/PdfPages"));

/** Icon ayon sa uri ng file (elemento, hindi component na ginagawa habang nagre-render) */
function fileIcon(file: PreviewFile, className: string) {
  if (file.url) return <Link2 className={className} />;
  const kind = previewKind(file.name, file.contentType);
  if (kind === "image") return <ImageIcon className={className} />;
  if (kind === "pdf" || kind === "text") return <FileText className={className} />;
  return <FileIcon className={className} />;
}

/** Unang 200 KB ng text file */
function TextBody({ url }: { url: string }) {
  const [text, setText] = useState<{ url: string; value: string } | null>(null);
  useEffect(() => {
    let cancelled = false;
    void fetch(url)
      .then((r) => r.blob())
      .then((b) => b.slice(0, 200 * 1024).text())
      .then((value) => {
        if (!cancelled) setText({ url, value });
      })
      .catch(() => {
        if (!cancelled) setText({ url, value: "" });
      });
    return () => {
      cancelled = true;
    };
  }, [url]);
  if (!text || text.url !== url) return <Skeleton className="h-64 w-full" />;
  return (
    <pre className="max-h-[70dvh] overflow-auto whitespace-pre-wrap break-words rounded-lg border bg-muted/30 p-3 text-xs">
      {text.value || "This file is empty."}
    </pre>
  );
}

function Empty({ icon, title, children }: { icon: ReactNode; title: string; children?: ReactNode }) {
  return (
    <div className="flex flex-col items-center gap-3 rounded-lg border border-dashed px-4 py-10 text-center">
      <span className="flex h-11 w-11 items-center justify-center rounded-full bg-muted text-muted-foreground">{icon}</span>
      <p className="text-sm font-medium">{title}</p>
      {children}
    </div>
  );
}

interface BodyProps {
  file: PreviewFile;
  /** Taas ng PDF/larawan (inline sa ibang dialog: mas maikli) */
  tall?: boolean;
}

/** Ang laman ng preview + ang mga aksyon (Download, New tab). Iisa para sa inline at sa dialog. */
function PreviewBody({ file, tall = true }: BodyProps) {
  const big = (file.size ?? 0) > LARGE_ON_PHONE && isCoarsePointer();
  const [allowedPath, setAllowedPath] = useState<string | null>(null);
  const allowed = !big || allowedPath === file.path;
  const blob = useFileBlob(file.url ? null : (file.path ?? null), allowed);
  const [pdfFailed, setPdfFailed] = useState<string | null>(null);
  const kind = previewKind(file.name, blob.type || file.contentType);
  const inlinePdf = inlinePdfSupported();
  const height = tall ? "h-[70dvh]" : "h-[55dvh]";

  if (file.url) {
    return (
      <Empty icon={<Link2 className="h-5 w-5" />} title="This is a link, not a file.">
        <p className="max-w-sm break-all text-xs text-muted-foreground">{file.url}</p>
        <Button
          type="button"
          onClick={() => {
            if (!openExternalLink(file.url!)) notify.error("That link can't be opened.");
          }}
        >
          <ExternalLink className="h-4 w-4" /> Open link
        </Button>
      </Empty>
    );
  }

  const ready = blob.status === "ready" && blob.url;
  const actions = (
    <div className="flex flex-wrap items-center gap-2">
      <span className="mr-auto min-w-0 truncate text-xs text-muted-foreground">
        {formatFileSize(blob.size ?? file.size) || " "}
      </span>
      <Button type="button" variant="outline" size="sm" disabled={!ready} onClick={() => ready && openBlobInNewTab(blob.url!)}>
        <ExternalLink className="h-3.5 w-3.5" /> Open in new tab
      </Button>
      <Button type="button" variant="outline" size="sm" disabled={!ready} onClick={() => ready && saveBlob(blob.url!, file.name)}>
        <Download className="h-3.5 w-3.5" /> Download
      </Button>
    </div>
  );

  let content: ReactNode;
  if (!allowed) {
    content = (
      <Empty icon={<FileIcon className="h-5 w-5" />} title={`This file is ${formatFileSize(file.size)}.`}>
        <p className="max-w-sm text-xs text-muted-foreground">Loading it uses a lot of mobile data.</p>
        <Button type="button" onClick={() => setAllowedPath(file.path ?? null)}>Load preview</Button>
      </Empty>
    );
  } else if (blob.status === "offline") {
    content = (
      <Empty icon={<WifiOff className="h-5 w-5" />} title="You're offline.">
        <p className="text-xs text-muted-foreground">Files open when you're back online.</p>
        <Button type="button" variant="outline" onClick={blob.retry}>
          <RefreshCw className="h-4 w-4" /> Try again
        </Button>
      </Empty>
    );
  } else if (blob.status === "error") {
    content = (
      <Empty icon={<AlertTriangle className="h-5 w-5" />} title="Couldn't load the file.">
        <p className="max-w-sm text-xs text-muted-foreground">{blob.error}</p>
        <Button type="button" variant="outline" onClick={blob.retry}>
          <RefreshCw className="h-4 w-4" /> Try again
        </Button>
      </Empty>
    );
  } else if (!ready) {
    content = (
      <div className="flex flex-col gap-2" aria-busy="true" aria-live="polite">
        <Skeleton className={cn("w-full", height)} />
        {blob.progress !== null && (
          <div className="h-1.5 w-full overflow-hidden rounded-full bg-muted" role="progressbar" aria-valuenow={blob.progress}
            aria-valuemin={0} aria-valuemax={100} aria-label="Loading file">
            <div className="h-full bg-primary transition-[width]" style={{ width: `${blob.progress}%` }} />
          </div>
        )}
      </div>
    );
  } else if (kind === "image") {
    content = (
      <div className={cn("flex w-full items-center justify-center overflow-auto rounded-lg border bg-muted/30", height)}>
        <img src={blob.url!} alt={file.name} className="max-h-full max-w-full touch-pinch-zoom object-contain" />
      </div>
    );
  } else if (kind === "pdf" && inlinePdf) {
    content = <iframe title={file.name} src={blob.url!} className={cn("w-full rounded-lg border bg-white", height)} />;
  } else if (kind === "pdf") {
    content = (
      <div className="flex flex-col gap-3">
        <div role="note" className="flex items-start gap-2 rounded-lg border bg-muted/40 p-3 text-xs text-muted-foreground">
          <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
          <p>
            This browser can't show PDFs inside the page, so here's a simple view of each page. If it looks wrong, use
            <span className="font-medium text-foreground"> Open in new tab</span> or
            <span className="font-medium text-foreground"> Download</span>.
          </p>
        </div>
        {pdfFailed === blob.url ? (
          <Empty icon={<FileText className="h-5 w-5" />} title="Preview isn't available for this PDF." />
        ) : (
          <div className={cn("overflow-y-auto overscroll-contain rounded-lg bg-muted/30 p-2", height)}>
            <Suspense fallback={<Skeleton className="aspect-[1/1.414] w-full" />}>
              <PdfPages url={blob.url!} name={file.name} onError={() => setPdfFailed(blob.url)} />
            </Suspense>
          </div>
        )}
      </div>
    );
  } else if (kind === "text") {
    content = <TextBody url={blob.url!} />;
  } else {
    content = (
      <Empty icon={fileIcon(file, "h-5 w-5")} title="Preview isn't available for this file type.">
        <p className="max-w-sm text-xs text-muted-foreground">Download it to open it in another app.</p>
        <Button type="button" onClick={() => saveBlob(blob.url!, file.name)}>
          <Download className="h-4 w-4" /> Download
        </Button>
      </Empty>
    );
  }

  return (
    <div className="flex min-w-0 flex-col gap-2">
      {actions}
      {content}
    </div>
  );
}

/** Pangalang ipinapakita sa tab at sa linya ng pangalan: ang link ay gaya ng dati; ang file ay walang UUID o storage key */
const nameOf = (f: PreviewFile) => (f.path ? shownFileName(f.name) : f.name);

/**
 * Pangalan ng file gaya ng pag-upload ng student (sa screen ng coordinator). Buo at bumabalot kapag mahaba
 * (makikita sa phone), at nasa title rin. "Uploaded file" kapag walang pangalan (lumang upload).
 */
export function FileNameLine({ file, className }: { file: PreviewFile; className?: string }) {
  const name = nameOf(file);
  return (
    <p data-file-name className={cn("flex min-w-0 items-start gap-1.5 text-sm text-muted-foreground", className)} title={name}>
      <span className="mt-0.5 shrink-0">{fileIcon(file, "h-3.5 w-3.5")}</span>
      <span className="min-w-0 [overflow-wrap:anywhere]">{name}</span>
    </p>
  );
}

/** Mga tab ng file kapag higit sa isa */
function FileTabs({ files, index, onChange, named }: {
  files: PreviewFile[];
  index: number;
  onChange: (i: number) => void;
  /** Screen ng coordinator: malinis na pangalan at buong pangalan sa title */
  named?: boolean;
}) {
  if (files.length < 2) return null;
  return (
    <div className="flex gap-1.5 overflow-x-auto pb-1" role="tablist" aria-label="Files">
      {files.map((f, i) => {
        return (
          <Button
            key={`${f.path ?? f.url}-${i}`}
            type="button"
            role="tab"
            aria-selected={i === index}
            size="sm"
            variant={i === index ? "default" : "outline"}
            className="max-w-52 shrink-0"
            onClick={() => onChange(i)}
            {...(named ? { title: nameOf(f) } : {})}
          >
            {fileIcon(f, "h-3.5 w-3.5")}
            <span className="truncate">{named ? nameOf(f) : f.name}</span>
          </Button>
        );
      })}
    </div>
  );
}

interface InlineProps {
  files: PreviewFile[];
  /** Walang laman */
  emptyText?: string;
  tall?: boolean;
  className?: string;
  /** Ipakita ang pangalan ng file sa itaas ng preview (mga screen ng coordinator) */
  showFileName?: boolean;
}

/** Preview sa loob ng ibang view (hal. View work sa Tracking, signed copy ng evaluation) */
export function FilePreviewInline({ files, emptyText = "Nothing has been uploaded yet.", tall, className, showFileName }: InlineProps) {
  const [index, setIndex] = useState(0);
  const i = Math.min(index, Math.max(0, files.length - 1));
  if (files.length === 0) {
    return (
      <p className={cn("rounded-lg border border-dashed px-3 py-6 text-center text-sm text-muted-foreground", className)}>
        {emptyText}
      </p>
    );
  }
  return (
    <div className={cn("flex min-w-0 flex-col gap-2", className)}>
      <FileTabs files={files} index={i} onChange={setIndex} named={showFileName} />
      {showFileName && <FileNameLine file={files[i]} />}
      <PreviewBody key={`${files[i].path ?? files[i].url}-${i}`} file={files[i]} tall={tall} />
    </div>
  );
}

interface DialogProps {
  files: PreviewFile[];
  index: number;
  onIndexChange: (index: number) => void;
  onClose: () => void;
  /** Pamagat sa itaas (default: pangalan ng file) */
  title?: string;
  description?: string;
  /** Ipakita ang pangalan ng file sa ilalim ng pamagat (mga screen ng coordinator) */
  showFileName?: boolean;
}

/** Preview sa modal (buong screen sa phone). ←/→ para lumipat ng file. */
export function FilePreviewDialog({ files, index, onIndexChange, onClose, title, description, showFileName }: DialogProps) {
  const file = files[index];
  useEffect(() => {
    if (files.length < 2) return;
    function onKey(e: KeyboardEvent) {
      const t = e.target as HTMLElement | null;
      if (t?.closest("input, textarea, select, [contenteditable='true']")) return;
      if (e.key === "ArrowLeft" && index > 0) onIndexChange(index - 1);
      if (e.key === "ArrowRight" && index < files.length - 1) onIndexChange(index + 1);
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [files.length, index, onIndexChange]);

  if (!file) return null;
  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent
        size="3xl"
        className="max-sm:h-dvh max-sm:max-h-dvh max-sm:max-w-full max-sm:rounded-none sm:max-w-5xl"
      >
        <DialogHeader>
          <DialogTitle className="truncate">{title ?? file.name}</DialogTitle>
          {showFileName ? (
            // Ang pangalan ng file sa ilalim ng pamagat (ang pamagat ay pangalan ng student)
            <DialogDescription render={<div />}>
              {description && <span className="block">{description}</span>}
              <FileNameLine file={file} />
            </DialogDescription>
          ) : (
            <DialogDescription className={description ? undefined : "sr-only"}>
              {description ?? `Preview of ${file.name}`}
            </DialogDescription>
          )}
        </DialogHeader>
        <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain px-4 py-4 sm:px-6">
          <FileTabs files={files} index={index} onChange={onIndexChange} named={showFileName} />
          <PreviewBody key={`${file.path ?? file.url}-${index}`} file={file} />
        </div>
      </DialogContent>
    </Dialog>
  );
}
