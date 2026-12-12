import { useRef, useState, type RefObject } from "react";
import { cn } from "@/lib/utils";
import { photoOfLabel, viewPhotoLabel } from "@/lib/studentPhoto";
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";

/**
 * Ang bilog na photo ng student na nabubuksan nang mas malaki (para sa coordinator). Ginagamit lang kapag MAY photo:
 * ang initials ay hindi button (walang modal, walang hover). Ang modal ay ang parehong blob URL (ang naka-store na
 * 512 px), kaya walang dagdag na request.
 */
export function ViewablePhoto({ url, name, className }: { url: string; name: string; className?: string }) {
  const [open, setOpen] = useState(false);
  const button = useRef<HTMLButtonElement>(null);
  return (
    <>
      <button ref={button} type="button" aria-label={viewPhotoLabel(name)} aria-haspopup="dialog" onClick={() => setOpen(true)}
        className={cn("relative inline-flex shrink-0 cursor-zoom-in items-center justify-center overflow-hidden rounded-full bg-muted outline-none transition-shadow hover:ring-2 hover:ring-ring/60 focus-visible:ring-3 focus-visible:ring-ring/50", className)}>
        <img src={url} alt="" className="h-full w-full object-cover" draggable={false} />
      </button>
      <PhotoViewerDialog open={open} onOpenChange={setOpen} url={url} name={name} returnFocus={button} />
    </>
  );
}

/**
 * Ang modal: malaking photo, ang pangalan at Close. Esc at pag-click sa labas ay nagsasara; bumabalik ang focus sa avatar.
 * nestedBackdrop: nasa loob ito ng drawer o ng "View work", kaya kailangan ng sariling backdrop para magsara sa labas.
 */
export function PhotoViewerDialog({ open, onOpenChange, url, name, returnFocus }: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  url: string;
  name: string;
  returnFocus?: RefObject<HTMLElement | null>;
}) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent showCloseButton={false} nestedBackdrop finalFocus={returnFocus} className="sm:max-w-[27rem]">
        <DialogHeader>
          <DialogTitle className="truncate leading-normal">
            <span className="sr-only">Photo of </span>
            {name}
          </DialogTitle>
        </DialogHeader>
        <img src={url} alt={photoOfLabel(name)} width={512} height={512} draggable={false}
          className="mx-auto aspect-square h-auto w-full max-w-[400px] rounded-lg bg-muted object-contain" />
        <DialogFooter showCloseButton />
      </DialogContent>
    </Dialog>
  );
}
