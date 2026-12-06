import { contactError } from "@/lib/company";

/**
 * Batch 16: mga contact number ng student. Kapareho ng backend (util/ContactNumbers): hanggang 5 (3 sa setup),
 * ang una ang pangunahin, walang doble (ayon sa mga digit), " / " sa pagitan kapag isang linya.
 */
export const CONTACT_MAX = 5;
export const CONTACT_SETUP_MAX = 3;
export const CONTACT_SEPARATOR = " / ";

/** Ang mga numero ng isang student (ang contacts kung mayroon, kung wala ang iisang contact) */
export function contactsOf(s: { contact?: string | null; contacts?: string[] | null }): string[] {
  if (s.contacts && s.contacts.length > 0) return s.contacts;
  const one = s.contact?.trim();
  return one ? [one] : [];
}

/** "0917 123 4567 / 0928 765 4321" o null */
export function joinContacts(list: string[]): string | null {
  const all = list.map((v) => v.trim()).filter(Boolean);
  return all.length > 0 ? all.join(CONTACT_SEPARATOR) : null;
}

function key(v: string) {
  const digits = v.replace(/\D/g, "");
  return digits || v.trim().toLowerCase();
}

/**
 * Ang mga numerong ipapadala (walang laman at doble ay inaalis) at ang mali bawat kahon (ayon sa index).
 * tooMany = higit sa max.
 */
export function checkContacts(list: string[], max = CONTACT_MAX) {
  const errors: Record<number, string> = {};
  const values: string[] = [];
  const seen = new Set<string>();
  list.forEach((raw, i) => {
    const v = raw.trim();
    if (!v) return;
    const e = /[/,;]/.test(v) ? "Put one number in each box." : contactError(v);
    if (e) {
      errors[i] = e;
      return;
    }
    if (seen.has(key(v))) {
      errors[i] = "This number is already in the list.";
      return;
    }
    seen.add(key(v));
    values.push(v);
  });
  const tooMany = values.length > max ? `You can add up to ${max} contact numbers.` : null;
  return { values, errors, tooMany };
}

/** Isang linya ("a / b; c") para sa inline na pag-edit sa Students list: ang unang mali, o null */
export function contactsLineError(line: string, max = CONTACT_MAX) {
  const parts = line.split(/[/,;]/).map((v) => v.trim()).filter(Boolean);
  const c = checkContacts(parts, max);
  return c.tooMany ?? Object.values(c.errors)[0] ?? null;
}
