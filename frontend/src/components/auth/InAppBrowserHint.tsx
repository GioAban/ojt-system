import { useState } from "react";
import { Check, Copy, ExternalLink, Globe } from "lucide-react";
import { Button, buttonVariants } from "@/components/ui/button";
import { chromeIntentUrl, copyText, isAndroid } from "@/lib/inAppBrowser";
import { cn } from "@/lib/utils";

/**
 * Sa loob ng Messenger/Facebook at iba pang app, hinaharang ng Google ang sign-in. Paalala na buksan sa Chrome
 * o Safari, na may Copy link at (Android) Open in Chrome. Ang form sa ibaba ay gumagana pa rin.
 */
export function InAppBrowserHint({ purpose }: { purpose: "register" | "signin" }) {
  const [copied, setCopied] = useState<"idle" | "done" | "failed">("idle");
  const intent = isAndroid() ? chromeIntentUrl() : null;

  async function copy() {
    setCopied((await copyText(window.location.href)) ? "done" : "failed");
  }

  return (
    <div role="note" className="flex flex-col gap-3 rounded-xl border bg-muted/40 p-3 text-sm">
      <div className="flex items-start gap-2">
        <Globe className="mt-0.5 h-4 w-4 shrink-0 text-primary" aria-hidden="true" />
        <p>
          <span className="font-medium">To use Google, open this page in Chrome or Safari.</span>{" "}
          <span className="text-muted-foreground">
            Google sign-in doesn't work inside Messenger or Facebook.{" "}
            {purpose === "register" ? "You can also register with the form below." : "You can still sign in below."}
          </span>
        </p>
      </div>
      <div className="flex flex-col gap-2 sm:flex-row">
        {intent && (
          <a href={intent} className={cn(buttonVariants({ size: "lg" }), "h-11 sm:flex-1")}>
            <ExternalLink className="h-4 w-4" aria-hidden="true" /> Open in Chrome
          </a>
        )}
        <Button type="button" variant="outline" size="lg" className="h-11 sm:flex-1" onClick={copy}>
          {copied === "done" ? <Check className="h-4 w-4" /> : <Copy className="h-4 w-4" />}
          {copied === "done" ? "Link copied" : "Copy link"}
        </Button>
      </div>
      {copied === "failed" && (
        <p className="break-all text-xs text-muted-foreground">
          Copy this link and paste it in Chrome or Safari: {window.location.href}
        </p>
      )}
    </div>
  );
}
