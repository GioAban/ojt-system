import { Link } from "react-router-dom";
import { Hourglass } from "lucide-react";
import { cn } from "@/lib/utils";
import { buttonVariants } from "@/components/ui/button";

/**
 * Pagkatapos mag-register kapag mano-mano ang pag-verify ng coordinator (walang email na kailangang buksan),
 * o kapag Google ang ginamit at kailangan pa ng approval ng coordinator (variant="approval").
 */
export function WaitingPanel({
  firstName,
  coordinator,
  variant = "manual",
}: {
  firstName: string;
  coordinator?: string;
  variant?: "manual" | "approval";
}) {
  const approval = variant === "approval";
  return (
    <div className="flex flex-col items-center gap-3 py-2 text-center" role="status" aria-live="polite">
      <div className="rounded-full bg-primary/10 p-3 text-primary">
        <Hourglass className="h-7 w-7" />
      </div>
      <h1 className="text-lg font-semibold">Registration sent</h1>
      <p className="text-sm text-muted-foreground">
        Thanks{firstName ? `, ${firstName}` : ""}! {approval ? "Your Google account is verified. " : ""}Waiting for your
        coordinator{coordinator ? ` (${coordinator})` : ""} to {approval ? "approve your account" : "verify you"}.
      </p>
      <ul className="w-full rounded-lg bg-muted/50 px-4 py-3 text-left text-xs text-muted-foreground">
        <li>• You don't need to open any email to finish.</li>
        {approval ? (
          <li>• Once your coordinator approves you, sign in with Google on the login page.</li>
        ) : (
          <li>• You can log in once your coordinator verifies you. We'll email you when your account is ready.</li>
        )}
        <li>• If you made a mistake in your details, tell your coordinator: they can fix it before verifying.</li>
      </ul>
      <Link to="/login" className={cn(buttonVariants({ size: "lg" }), "w-full")}>
        Go to login
      </Link>
    </div>
  );
}
