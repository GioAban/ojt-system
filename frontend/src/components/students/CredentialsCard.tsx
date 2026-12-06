import { Copy, KeyRound } from "lucide-react";
import { notify } from "@/lib/notify";
import type { AccountResult } from "@/types/students";
import { Button } from "@/components/ui/button";

interface Props {
  result: AccountResult;
  onDone: () => void;
}

/**
 * Batch 16: ang tuntunin ng pansamantalang password na sasabihin ng coordinator sa student. Walang password na
 * ipinapakita o kinokopya: ang student ang bubuo nito mula sa Student ID at mga inisyal.
 */
export function CredentialsCard({ result, onDone }: Props) {
  const message =
    `Your OJT System login is ready.\n` +
    `Sign in at ${window.location.origin}/login with your Student ID.\n` +
    `Temporary password: your Student ID + the first letter of your first name + the first letter of your last name, ` +
    `in capital letters (example: 2021-00123 + Juan + Dela Cruz = 2021-00123JD).\n` +
    (result.expiresAt ? `It works until ${result.expiresAt}. ` : "") +
    `You'll choose your own password right after you sign in.`;

  async function copy() {
    try {
      await navigator.clipboard.writeText(message);
      notify.success("Message copied.");
    } catch {
      notify.error("Couldn't copy. Select the text and copy it manually.");
    }
  }

  return (
    <div className="flex flex-col gap-2 rounded-lg border border-emerald-300 bg-emerald-50 p-3 text-sm dark:border-emerald-900 dark:bg-emerald-950/40">
      <p className="flex items-center gap-2 font-medium"><KeyRound className="h-4 w-4" aria-hidden /> Login ready for {result.name}</p>
      <p className="text-muted-foreground">
        Tell them: temporary password = <span className="font-medium text-foreground">{result.example}</span>, in capital
        letters{result.expiresAt ? `, until ${result.expiresAt}` : ""}. They set up their account on first sign-in.
      </p>
      <div className="flex gap-2">
        <Button type="button" size="sm" variant="outline" onClick={() => void copy()}>
          <Copy className="h-4 w-4" /> Copy message
        </Button>
        <Button type="button" size="sm" variant="ghost" onClick={onDone}>Done</Button>
      </div>
    </div>
  );
}
