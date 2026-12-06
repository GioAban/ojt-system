import { Link } from "react-router-dom";
import { Info } from "lucide-react";
import { editCompanyHref, NO_FREE_SLOTS } from "@/lib/companyDepartments";
import { cn } from "@/lib/utils";

/**
 * Batch 17: mensahe sa paglalagay ng student. Kapag walang bakanteng slot ang company na walang department,
 * may link sa Edit company (hindi kailanman isang tahimik na walang-lamang listahan).
 */
export function PlacementProblem({ message, companyId, tone = "error", className }: {
  message: string;
  companyId?: number | null;
  /** info = paliwanag lang (hal. "This company has no departments…") */
  tone?: "error" | "info";
  className?: string;
}) {
  const needsSlots = message.startsWith(NO_FREE_SLOTS) || /Increase the slots in Edit company/.test(message);
  return (
    <div role={tone === "error" ? "alert" : "status"}
      className={cn("flex items-start gap-2 rounded-lg p-3 text-sm",
        tone === "error" ? "bg-destructive/10 text-destructive" : "bg-muted text-foreground", className)}>
      {tone === "info" && <Info className="mt-0.5 h-4 w-4 shrink-0 text-muted-foreground" aria-hidden />}
      <p className="min-w-0">
        {message}
        {needsSlots && companyId != null && (
          <>
            {" "}
            <Link to={editCompanyHref(companyId)} className="font-medium underline underline-offset-2 pointer-coarse:inline-block pointer-coarse:py-2">
              Edit company
            </Link>
          </>
        )}
      </p>
    </div>
  );
}
