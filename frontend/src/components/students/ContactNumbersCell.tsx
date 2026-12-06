import { useState } from "react";
import { Pencil } from "lucide-react";
import { Button } from "@/components/ui/button";
import { ContactNumbersEditor } from "@/components/students/ContactNumbersEditor";
import { checkContacts, joinContacts } from "@/lib/contactNumbers";
import { getErrorMessage } from "@/lib/errors";

interface Props {
  /** Ang mga numero ngayon, ang pangunahin muna */
  value: string[];
  /** Ipinapadala bilang isang linya ("a / b"); ang server ang naghihiwalay ulit */
  onSave: (joined: string) => Promise<void>;
}

/** Batch 16: mga contact number sa drawer ng coordinator: tingnan, at i-edit sa iisang form (hanggang 5) */
export function ContactNumbersCell({ value, onSave }: Props) {
  const [editing, setEditing] = useState(false);
  const [draft, setDraft] = useState<string[]>([]);
  const [errors, setErrors] = useState<Record<number, string>>({});
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  function start() {
    setDraft(value.length > 0 ? value : [""]);
    setErrors({});
    setError(null);
    setEditing(true);
  }

  async function save() {
    const c = checkContacts(draft);
    setErrors(c.errors);
    setError(c.tooMany);
    if (c.tooMany || Object.keys(c.errors).length > 0) return;
    setSaving(true);
    try {
      await onSave(joinContacts(c.values) ?? "");
      setEditing(false);
    } catch (err) {
      setError(getErrorMessage(err, "Couldn't save the contact numbers."));
    } finally {
      setSaving(false);
    }
  }

  if (!editing) {
    return (
      <button type="button" onClick={start}
        className="group flex w-full items-start gap-1 rounded-md px-2 py-1 text-left hover:bg-muted focus-visible:outline-2"
        aria-label="Edit contact numbers">
        <span className={value.length === 0 ? "text-muted-foreground" : ""}>
          {value.length === 0 ? "Add a number" : value.map((v, i) => (
            <span key={i} className="block">
              {v}
              {i === 0 && value.length > 1 && <span className="text-xs text-muted-foreground"> (primary)</span>}
            </span>
          ))}
        </span>
        <Pencil className="ml-auto mt-1 h-3 w-3 shrink-0 opacity-50 group-hover:opacity-100" aria-hidden />
      </button>
    );
  }

  return (
    <div className="flex flex-col gap-2 px-2 py-1">
      <ContactNumbersEditor value={draft} errors={errors} error={error} disabled={saving}
        onChange={(v) => { setDraft(v); setErrors({}); setError(null); }} />
      <div className="flex gap-2">
        <Button type="button" size="sm" disabled={saving} onClick={() => void save()}>
          {saving ? "Saving..." : "Save"}
        </Button>
        <Button type="button" size="sm" variant="outline" disabled={saving} onClick={() => setEditing(false)}>Cancel</Button>
      </div>
    </div>
  );
}
