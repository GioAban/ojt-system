import type { PrivacyContact } from "@/lib/privacy";

/**
 * Batch 23: ang form ng director (Settings → Privacy notice). Parehong tuntunin ng PrivacyNoticeService sa server,
 * para makita agad ang mali bago mag-save (ang server pa rin ang huling sumusuri).
 */
export interface PrivacyForm {
  name: string;
  position: string;
  email: string;
  phone: string;
  retention: string;
}

export const PRIVACY_LIMITS = { name: 120, position: 120, email: 254, phone: 40, retention: 300 } as const;

const EMAIL = /^[^\s@<>]+@[^\s@<>]+\.[^\s@<>]+$/;
const PHONE = /^[0-9 +\-()/]+$/;
// eslint-disable-next-line no-control-regex -- sinasadya: hinaharangan ang control characters
const UNSAFE = /[\u0000-\u001f\u007f<>]/;

const LABELS: Record<keyof PrivacyForm, string> = {
  name: "Contact name",
  position: "Position / office",
  email: "Email",
  phone: "Phone",
  retention: "This text",
};

/** Trim; walang laman = hindi itinakda */
function clean(v: string) {
  return v.trim();
}

export function validatePrivacyForm(f: PrivacyForm): Partial<Record<keyof PrivacyForm, string>> {
  const e: Partial<Record<keyof PrivacyForm, string>> = {};
  const add = (k: keyof PrivacyForm, m: string) => {
    if (!e[k]) e[k] = m;
  };
  (Object.keys(PRIVACY_LIMITS) as (keyof PrivacyForm)[]).forEach((k) => {
    const v = clean(f[k]);
    if (!v) return;
    if (v.length > PRIVACY_LIMITS[k]) add(k, `${LABELS[k]} is too long (up to ${PRIVACY_LIMITS[k]} characters).`);
    if (UNSAFE.test(v)) add(k, "Remove the < > signs and line breaks.");
  });
  const email = clean(f.email);
  if (!email && (clean(f.name) || clean(f.position) || clean(f.phone))) {
    add("email", "Add an email so students can reach this contact.");
  }
  if (email && !EMAIL.test(email)) add("email", "Email doesn't look right (example: privacy@school.edu.ph).");
  const phone = clean(f.phone);
  if (phone && !PHONE.test(phone)) add("phone", "Use numbers, spaces and + - ( ) / only.");
  return e;
}

/** Ang contact na lalabas sa notice mula sa form (null kapag walang email = "contact your coordinator") */
export function contactFromForm(f: PrivacyForm): PrivacyContact | null {
  const email = clean(f.email);
  if (!email) return null;
  const opt = (v: string) => clean(v) || null;
  return { name: opt(f.name), position: opt(f.position), email, phone: opt(f.phone) };
}

/** Ang linya sa maikling acknowledgement screen */
export function contactSentence(contact: PrivacyContact | null): string {
  if (!contact) return "Contact your coordinator.";
  return contact.name ? `Contact ${contact.name} at ${contact.email}.` : `Contact ${contact.email}.`;
}

/** Para sa tel: link: mga numero at + lang */
export function telHref(phone: string) {
  return `tel:${phone.replace(/[^0-9+]/g, "")}`;
}
