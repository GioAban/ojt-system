import { useEffect, useRef, useState } from "react";
import { ShieldCheck } from "lucide-react";
import { PrivacyNoticeContent } from "@/components/privacy/PrivacyNoticeContent";
import { Button } from "@/components/ui/button";
import { Sheet, SheetContent, SheetDescription, SheetFooter, SheetHeader, SheetTitle } from "@/components/ui/sheet";

const HISTORY_FLAG = "privacySheet";

interface Props {
  open: boolean;
  onClose: () => void;
  /** "I agree": isinasara at nilalagyan ng tsek ang pagpayag. Wala = Close lang ang button. */
  onAgree?: () => void;
}

/**
 * Ang Privacy Notice sa loob ng parehong page (hindi lumilipat ng page), para walang mawalang tinype sa form.
 * Sa phone ay galing sa ibaba; sa mas malapad na screen ay nasa kanan. Ang Back ng browser habang bukas ito
 * ay isinasara lang ang notice (may isang history entry habang bukas), hindi umaalis sa form.
 */
export function PrivacySheet({ open, onClose, onAgree }: Props) {
  const [wide] = useState(() => typeof window !== "undefined" && window.matchMedia("(min-width: 640px)").matches);
  const pushed = useRef(false);
  const closeRef = useRef(onClose);
  useEffect(() => {
    closeRef.current = onClose;
  });

  useEffect(() => {
    if (!open) return;
    // Isang history entry habang bukas: ang Back ay isinasara ang notice
    try {
      window.history.pushState({ ...(window.history.state ?? {}), [HISTORY_FLAG]: true }, "");
      pushed.current = true;
    } catch {
      pushed.current = false;
    }
    const onPop = () => {
      pushed.current = false;
      closeRef.current();
    };
    window.addEventListener("popstate", onPop);
    return () => {
      window.removeEventListener("popstate", onPop);
      // Isinara gamit ang button: alisin ang entry na idinagdag namin (nananatili ang form)
      if (pushed.current && window.history.state?.[HISTORY_FLAG]) {
        pushed.current = false;
        window.history.back();
      }
    };
  }, [open]);

  return (
    <Sheet open={open} onOpenChange={(next) => { if (!next) onClose(); }}>
      <SheetContent side={wide ? "right" : "bottom"}
        className={wide ? "w-full sm:max-w-xl" : "max-h-[88dvh] rounded-t-2xl"}>
        <SheetHeader className="border-b">
          <SheetTitle className="flex items-center gap-2">
            <ShieldCheck className="h-5 w-5 text-primary" /> Privacy Notice
          </SheetTitle>
          <SheetDescription>Your details in the form stay as you typed them while you read this.</SheetDescription>
        </SheetHeader>
        <div className="min-h-0 flex-1 overflow-y-auto px-4">
          <PrivacyNoticeContent />
        </div>
        <SheetFooter className="border-t">
          {onAgree && (
            <Button type="button" size="lg" className="w-full" onClick={onAgree}>
              I agree
            </Button>
          )}
          <Button type="button" size="lg" variant="outline" className="w-full" onClick={onClose}>
            Close
          </Button>
        </SheetFooter>
      </SheetContent>
    </Sheet>
  );
}
