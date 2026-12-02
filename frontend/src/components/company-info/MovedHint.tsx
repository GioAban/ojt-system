import { useState } from "react";
import { Link } from "react-router-dom";
import { Info, X } from "lucide-react";
import { Button } from "@/components/ui/button";

function key() {
  try {
    return `company-information:moved-hint:${(localStorage.getItem("email") ?? "").trim().toLowerCase()}`;
  } catch {
    return "company-information:moved-hint:";
  }
}

/**
 * Batch 12: isang linya sa Companies na nagsasabing lumipat ang Company information. Puwedeng isara; tanda kada
 * coordinator sa device. Puwedeng alisin sa susunod na batch.
 */
export function MovedHint() {
  const [hidden, setHidden] = useState(() => {
    try {
      return localStorage.getItem(key()) === "1";
    } catch {
      return false;
    }
  });
  if (hidden) return null;
  return (
    <p className="mb-3 flex items-center gap-2 rounded-lg border bg-muted/40 px-3 py-2 text-sm text-muted-foreground">
      <Info className="h-4 w-4 shrink-0" aria-hidden />
      <span className="min-w-0 flex-1">
        Company information moved to{" "}
        <Link to="/coordinator/students?tab=company-info" className="text-primary underline underline-offset-2">Students</Link>
        {" "}and{" "}
        <Link to="/coordinator/tracking?tab=company-info" className="text-primary underline underline-offset-2">Tracking</Link>.
      </span>
      <Button type="button" variant="ghost" size="icon-sm" aria-label="Dismiss" onClick={() => {
        setHidden(true);
        try {
          localStorage.setItem(key(), "1");
        } catch {
          // walang storage
        }
      }}>
        <X className="h-4 w-4" />
      </Button>
    </p>
  );
}
