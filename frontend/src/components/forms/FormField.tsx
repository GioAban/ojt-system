import type { ReactNode } from "react";
import { RequiredMark } from "@/components/ui/label";

/**
 * Isang field ng form: label (may * kapag required, "(optional)" kapag hindi), ang input, at sa ilalim ang error
 * (id = `${id}-error`, para sa aria-describedby) o ang maikling paliwanag.
 */
export function FormField({
  id,
  label,
  required,
  hint,
  error,
  children,
}: {
  id: string;
  label: string;
  required?: boolean;
  hint?: ReactNode;
  error?: string;
  children: ReactNode;
}) {
  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="text-sm font-medium">
        {label}
        {required ? <RequiredMark /> : <span className="font-normal text-muted-foreground"> (optional)</span>}
      </label>
      {children}
      {error ? (
        <p id={`${id}-error`} className="text-xs text-destructive">
          {error}
        </p>
      ) : (
        hint && <p className="text-xs text-muted-foreground">{hint}</p>
      )}
    </div>
  );
}
