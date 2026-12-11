import { PROFILE_LABELS } from "@/lib/profileLabels";

/**
 * Ang paalalang "Finish your profile": kung ano ang kulang. Ang tuntunin ay nasa server pa rin (profileMissing ng
 * /student/requirements: contact, address, birthday, family, skills); dito ay ginagawa lang itong listahan na may label. Ang
 * "family" ay kulang kapag parehong blangko ang parent at guardian, kaya parehong nakalista ang dalawa.
 */
export type ReminderKey = "contacts" | "address" | "birthday" | "parent" | "guardian" | "skills" | "photo";

export interface ReminderItem {
  key: ReminderKey;
  label: string;
  /** Hindi kailangan (profile photo lang) */
  optional: boolean;
}

export const FAMILY_NOTE = "Your coordinator needs at least one of them.";
export const PHOTO_HINT = "Add a profile photo (optional)";

/** Mula sa profileMissing ng server; ang photo ay idinadagdag lang kapag alam nang wala (null, hindi undefined) */
export function reminderItems(missing: string[] | undefined, photoVersion: string | null | undefined): ReminderItem[] {
  const m = new Set(missing ?? []);
  const items: ReminderItem[] = [];
  const need = (key: ReminderKey, label: string) => items.push({ key, label, optional: false });
  if (m.has("contact")) need("contacts", PROFILE_LABELS.contacts);
  if (m.has("address")) need("address", PROFILE_LABELS.address);
  if (m.has("birthday")) need("birthday", PROFILE_LABELS.birthday);
  if (m.has("family")) {
    need("parent", PROFILE_LABELS.parent);
    need("guardian", PROFILE_LABELS.guardian);
  }
  if (m.has("skills")) need("skills", `${PROFILE_LABELS.skills} (at least one)`);
  if (photoVersion === null) items.push({ key: "photo", label: `${PROFILE_LABELS.photo} (optional)`, optional: true });
  return items;
}

/** warning: may kulang na kailangan; info: photo lang; null: walang ipapakita */
export function reminderTone(items: ReminderItem[]): "warning" | "info" | null {
  if (items.length === 0) return null;
  return items.some((i) => !i.optional) ? "warning" : "info";
}

/** Saan sa Profile: ang card, ang Edit nito (aria-label) at ang field na pagtutuunan */
export const ITEM_TARGET: Record<ReminderKey, { section: string; edit?: string; field?: string }> = {
  contacts: { section: "contact", edit: "Edit Contact and address", field: "pf-contact-contacts" },
  address: { section: "contact", edit: "Edit address" },
  birthday: { section: "personal", edit: "Edit Personal details", field: "pf-personal-birthday" },
  parent: { section: "family", edit: "Edit Parent or guardian", field: "pf-family-parent" },
  guardian: { section: "family", edit: "Edit Parent or guardian", field: "pf-family-guardian" },
  skills: { section: "skills" },
  photo: { section: "photo" },
};

export function isReminderKey(v: string): v is ReminderKey {
  return Object.prototype.hasOwnProperty.call(ITEM_TARGET, v);
}

/**
 * Sa Profile: mag-scroll sa card at buksan ang Edit nito (kung mayroon), saka ituon ang field. Walang nasesave.
 * Ibinabalik kung nakita ang card.
 */
export function goToProfileItem(key: ReminderKey): boolean {
  const t = ITEM_TARGET[key];
  const card = document.getElementById(t.section);
  if (!card) return false;
  card.scrollIntoView({ behavior: "smooth", block: "start" });
  const edit = t.edit ? card.querySelector<HTMLButtonElement>(`button[aria-label="${t.edit}"]`) : null;
  const focusField = () => {
    const field = t.field ? document.getElementById(t.field) : null;
    const target = field?.matches("input, textarea, select, button") ? field
      : field?.querySelector<HTMLElement>("input, textarea, select") ?? card.querySelector<HTMLElement>("input:not([type=file]), textarea, select, button");
    target?.focus({ preventScroll: true });
  };
  if (edit) {
    edit.click();
    // Ang address ay dialog na may sariling focus; ang iba ay nagbubukas sa loob ng card
    if (key !== "address") window.setTimeout(focusField, 60);
  } else {
    focusField();
  }
  return true;
}
