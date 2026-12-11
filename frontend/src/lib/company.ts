/**
 * Contact number: malayang teksto (anumang format, puwedeng higit sa isang numero, hal. "0917 555 6666 / 0998 123 4567").
 * Ang tanging tseke: haba (at may laman kung kailangan). Trim lang ang ginagawa sa server.
 */
export const CONTACT_MAX = 255;
export const CONTACT_HINT = "You can enter more than one number.";
export const CONTACT_TOO_LONG = `Keep it under ${CONTACT_MAX} characters.`;

/** null = walang mali. required: kailangang may laman. */
export function contactError(v: string, required = false, emptyMessage = "Enter a contact number.") {
  const t = v.trim();
  if (!t) return required ? emptyMessage : null;
  return t.length > CONTACT_MAX ? CONTACT_TOO_LONG : null;
}

/**
 * Nature of business: kapag "Other", kailangan ang paliwanag (max 100). Hindi ito idinadagdag sa listahan.
 */
export const NATURE_OTHER_MAX = 100;
export const NATURE_OTHER_LABEL = "Please specify the nature of business";

export function isOtherNature(natures: { id: number; name: string }[], natureId: string | number | null | undefined) {
  if (natureId === null || natureId === undefined || natureId === "") return false;
  const n = natures.find((x) => String(x.id) === String(natureId));
  return Boolean(n && n.name.trim().toLowerCase() === "other");
}

/** Batch 35: opsyonal na ang nature; ito ang ipinapakita kapag wala */
export const NATURE_NOT_SPECIFIED = "Not specified";

export function natureLabel(v: string | null | undefined) {
  return v && v.trim() ? v : NATURE_NOT_SPECIFIED;
}

export function natureOtherError(isOther: boolean, v: string) {
  if (!isOther) return null;
  const t = v.trim();
  if (!t) return "Please specify the nature of business.";
  return t.length > NATURE_OTHER_MAX ? `Keep it under ${NATURE_OTHER_MAX} characters.` : null;
}

export const EMAIL_PATTERN = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;

export function isApproved(status: string) {
  return status.trim().toUpperCase() === "APPROVED";
}

/**
 * Pinagsasaluhang tseke ng supervisor (company at department).
 * Lahat opsyonal; kapag may pangalan, kailangan ang posisyon, at baliktad.
 * Ibinabalik ang mga error na naka-key sa "name", "position", "contact" at "email".
 */
export interface SupervisorValue {
  name: string;
  position: string;
  contact: string;
  email: string;
}

export type SupervisorErrors = Partial<Record<keyof SupervisorValue, string>>;

export const EMPTY_SUPERVISOR: SupervisorValue = { name: "", position: "", contact: "", email: "" };

/** May laman ba kahit isang field ng supervisor */
export function hasSupervisor(s: SupervisorValue) {
  return Boolean(s.name.trim() || s.position.trim() || s.contact.trim() || s.email.trim());
}

/** Itinuturing na blangko ang lumang placeholder na "N/A" */
export function cleanSupervisorText(v: string | null | undefined) {
  const t = (v ?? "").trim();
  return t.toUpperCase() === "N/A" ? "" : t;
}

/**
 * Inaalis ang error ng field na binago. Magkapares ang pangalan at posisyon, kaya parehong inaalis.
 */
export function clearSupervisorError(errors: SupervisorErrors, key: keyof SupervisorValue): SupervisorErrors {
  const next = { ...errors };
  delete next[key];
  if (key === "name" || key === "position") {
    delete next.name;
    delete next.position;
  }
  return next;
}

export function validateSupervisor(s: SupervisorValue): SupervisorErrors {
  const errors: SupervisorErrors = {};
  const name = s.name.trim();
  const position = s.position.trim();
  const contact = s.contact.trim();
  const email = s.email.trim();

  if (name && !position) errors.position = "Enter the supervisor's position.";
  if (!name && position) errors.name = "Enter the supervisor's name.";
  const contactProblem = contactError(contact);
  if (contactProblem) errors.contact = contactProblem;
  if (email && !EMAIL_PATTERN.test(email)) errors.email = "Enter a valid email address.";
  return errors;
}

/** Batch 28: bawal ang < at > sa mga opsyonal na field ng company at ng immediate supervisor */
export const NO_ANGLE = "Don't use < or >.";
export const OPTIONAL_TEXT_MAX = 255;

export function hasAngle(v: string | null | undefined) {
  return Boolean(v && /[<>]/.test(v));
}

/** Batch 28: contact number ng company: opsyonal; sinusuri kapag may laman. null = ayos */
export function companyContactError(v: string) {
  if (hasAngle(v)) return NO_ANGLE;
  return contactError(v);
}

/** Batch 28: posisyon ng immediate supervisor: opsyonal; sinusuri kapag may laman. null = ayos */
export function supervisorPositionError(v: string) {
  const t = v.trim();
  if (hasAngle(t)) return NO_ANGLE;
  return t.length > OPTIONAL_TEXT_MAX ? `Keep it under ${OPTIONAL_TEXT_MAX} characters.` : null;
}

/** Batch 28: email ng immediate supervisor: opsyonal; sinusuri kapag may laman. null = ayos */
export function supervisorEmailError(v: string) {
  const t = v.trim();
  if (!t) return null;
  return t.length > OPTIONAL_TEXT_MAX || !EMAIL_PATTERN.test(t) ? "Enter a valid email address." : null;
}

/**
 * Immediate supervisor ng company: ang pangalan lang ang kailangan (Batch 28). Ang posisyon, contact number at
 * email ay opsyonal pero sinusuri kapag may laman (haba, format ng email, walang < >).
 */
export function validateSupervisorRequired(s: SupervisorValue): SupervisorErrors {
  const errors: SupervisorErrors = {};
  if (!s.name.trim()) errors.name = "Enter the immediate supervisor's name.";
  const position = supervisorPositionError(s.position);
  if (position) errors.position = position;
  const contact = companyContactError(s.contact);
  if (contact) errors.contact = contact;
  const email = supervisorEmailError(s.email);
  if (email) errors.email = email;
  return errors;
}

/**
 * Ang ipinapakitang sariling supervisor ng department (null = ang immediate supervisor ng company ang gamit).
 * Kapareho ng SupervisorResolver: ang N/A ay walang sariling supervisor, maliban sa lumang datos kapag walang
 * immediate supervisor ang company.
 */
export function ownDepartmentSupervisor<D extends { name: string | null; supervisorFullname: string | null }>(
  company: { supervisorName: string | null },
  d: D,
): D | null {
  const own = cleanSupervisorText(d.supervisorFullname);
  if (!own) return null;
  const na = !d.name || !d.name.trim() || d.name.trim().toUpperCase() === "N/A";
  if (na && cleanSupervisorText(company.supervisorName)) return null;
  return d;
}

/**
 * Walang immediate supervisor ang company (para sa badge na "Supervisor info missing").
 * Batch 28: ang pangalan lang ang kailangan; ang posisyon, contact number at email ay opsyonal.
 */
export function supervisorMissing(c: { supervisorName: string | null; supervisorPosition: string | null; supervisorContactNumber: string | null; supervisorEmail: string | null }) {
  const blank = (v: string | null) => !v || !v.trim() || v.trim().toUpperCase() === "N/A";
  return blank(c.supervisorName);
}
