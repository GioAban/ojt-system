import { Plus, Star, Trash2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { CONTACT_MAX } from "@/lib/contactNumbers";

interface Props {
  /** Ang mga kahon, sa ayos; ang una ang pangunahing numero */
  value: string[];
  onChange: (next: string[]) => void;
  /** 3 sa setup, 5 sa iba */
  max?: number;
  /** Mali bawat kahon (ayon sa index) */
  errors?: Record<number, string>;
  /** Mali sa buong listahan (hal. sagot ng server) */
  error?: string | null;
  /** id ng unang kahon (para sa label at sa paalala sa Home) */
  id?: string;
  disabled?: boolean;
}

/**
 * Batch 16: hanggang 5 contact number (3 sa setup). Ang una ang pangunahin (iyon ang nasa Annex C/D);
 * "Make primary" ay inililipat sa itaas. Opsyonal lahat.
 */
export function ContactNumbersEditor({ value, onChange, max = CONTACT_MAX, errors = {}, error, id, disabled }: Props) {
  const boxes = value.length > 0 ? value : [""];
  const canAdd = boxes.length < max && boxes[boxes.length - 1].trim() !== "";

  function set(i: number, v: string) {
    onChange(boxes.map((b, j) => (j === i ? v : b)));
  }
  function remove(i: number) {
    onChange(boxes.filter((_, j) => j !== i));
  }
  function makePrimary(i: number) {
    onChange([boxes[i], ...boxes.filter((_, j) => j !== i)]);
  }

  return (
    <div className="flex flex-col gap-2">
      {boxes.map((b, i) => (
        <div key={i} className="flex flex-col gap-1">
          <div className="flex items-center gap-2">
            <Input
              id={i === 0 ? id : undefined}
              type="tel"
              inputMode="tel"
              autoComplete={i === 0 ? "tel" : "off"}
              value={b}
              disabled={disabled}
              placeholder={i === 0 ? "e.g. 0917 123 4567" : "Another number"}
              aria-label={i === 0 ? "Primary contact number" : `Contact number ${i + 1}`}
              aria-invalid={Boolean(errors[i])}
              onChange={(e) => set(i, e.target.value)}
              className="min-w-0 flex-1"
            />
            {i > 0 && (
              <Button type="button" variant="ghost" size="sm" disabled={disabled || !b.trim()}
                onClick={() => makePrimary(i)} aria-label={`Make number ${i + 1} the primary number`}>
                <Star className="h-4 w-4" aria-hidden /> <span className="max-sm:sr-only">Make primary</span>
              </Button>
            )}
            {(i > 0 || boxes.length > 1 || b.trim()) && (
              <Button type="button" variant="ghost" size="icon" disabled={disabled} onClick={() => remove(i)}
                aria-label={`Remove contact number ${i + 1}`}>
                <Trash2 className="h-4 w-4" aria-hidden />
              </Button>
            )}
          </div>
          {i === 0 && boxes.length > 1 && !errors[0] && (
            <span className="text-xs text-muted-foreground">Primary number. This is the one printed on reports.</span>
          )}
          {errors[i] && <span className="text-xs text-destructive">{errors[i]}</span>}
        </div>
      ))}
      {boxes.length < max && (
        <Button type="button" variant="outline" size="sm" className="self-start" disabled={disabled || !canAdd}
          onClick={() => onChange([...boxes, ""])}>
          <Plus className="h-4 w-4" aria-hidden /> Add another number
        </Button>
      )}
      {error && <span className="text-xs text-destructive">{error}</span>}
    </div>
  );
}
