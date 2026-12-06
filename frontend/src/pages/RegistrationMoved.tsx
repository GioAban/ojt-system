import { Link } from "react-router-dom";
import { UserRoundCheck } from "lucide-react";
import { AuthShell } from "@/components/auth/AuthShell";
import { Button } from "@/components/ui/button";

/**
 * Batch 16: ang lumang /join at /verify-email (mga link at QR sa group chat, lumang email). Wala nang sariling
 * pagpaparehistro: ang coordinator ang gumagawa ng account.
 */
export default function RegistrationMoved() {
  return (
    <AuthShell label="Sign in">
      <div className="flex flex-col items-center gap-3 text-center">
        <span className="flex h-12 w-12 items-center justify-center rounded-full bg-primary/10 text-primary">
          <UserRoundCheck className="h-6 w-6" aria-hidden />
        </span>
        <h1 className="text-lg font-semibold">Registration is now done by your coordinator</h1>
        <p className="text-sm text-muted-foreground">
          Sign in with your Student ID and the temporary password your coordinator gave you. You'll set up your own
          password after that.
        </p>
        <p className="text-sm text-muted-foreground">
          No temporary password yet? Ask your OJT coordinator.
        </p>
        <Button size="lg" className="mt-2 h-11 w-full text-base" render={<Link to="/login" />} nativeButton={false}>
          Go to sign in
        </Button>
      </div>
    </AuthShell>
  );
}
