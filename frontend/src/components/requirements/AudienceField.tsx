import { cn } from "@/lib/utils";
import { AUDIENCE_OPTIONS, type Audience } from "@/lib/audience";

interface AudienceFieldProps {
  value: Audience;
  onChange: (value: Audience) => void;
  hint: string;
  /** dagdag na linya (hal. ilan ang walang kasarian) */
  note?: string | null;
  disabled?: boolean;
}

/** Batch 21: "Who needs this?" (opsyonal; Everyone ang default). Pareho ang hitsura ng ibang pagpipilian sa app. */
export function AudienceField({ value, onChange, hint, note, disabled }: AudienceFieldProps) {
  return (
    <div className="flex flex-col gap-2">
      <p id="req-audience-label" className="text-sm font-medium">
        Who needs this?
      </p>
      <div
        role="radiogroup"
        aria-labelledby="req-audience-label"
        aria-describedby="req-audience-hint"
        className="flex w-full flex-col overflow-hidden rounded-lg border sm:inline-flex sm:w-auto sm:flex-row sm:self-start"
      >
        {AUDIENCE_OPTIONS.map((o, i) => (
          <button
            key={o.value}
            type="button"
            role="radio"
            aria-checked={value === o.value}
            disabled={disabled}
            onClick={() => onChange(o.value)}
            className={cn(
              "min-h-10 px-4 text-left text-sm font-medium transition-colors pointer-coarse:min-h-12 sm:text-center",
              i > 0 && "border-t sm:border-t-0 sm:border-l",
              value === o.value ? "bg-primary text-primary-foreground" : "bg-background hover:bg-muted",
            )}
          >
            {o.label}
          </button>
        ))}
      </div>
      <p id="req-audience-hint" className="text-sm text-muted-foreground">
        {hint}
      </p>
      {note && <p className="text-sm text-muted-foreground">{note}</p>}
    </div>
  );
}
