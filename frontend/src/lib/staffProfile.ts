import { checkContacts } from "@/lib/contactNumbers";

/**
 * Batch 27: mga patakaran at teksto ng Profile ng coordinator at ng director. Kapareho ng server
 * (ProfileRules, StaffPasswordService, PasswordRules); ang server pa rin ang huling nagpapasya.
 */

export const NAME_MIN = 2;
export const NAME_MAX = 100;
export const POSITION_MAX = 100;
/** Haba ng dati nang directors.contact */
export const DIRECTOR_CONTACT_MAX = 255;
export const PASSWORD_MIN = 8;
export const PASSWORD_MAX_BYTES = 72;

export const MSG = {
  nameRequired: "Enter your full name.",
  nameShort: `Your name must be at least ${NAME_MIN} characters.`,
  nameLong: `Your name can be up to ${NAME_MAX} characters.`,
  nameChars: "Use letters, spaces and . , ' - only.",
  positionLong: `Position can be up to ${POSITION_MAX} characters.`,
  noAngle: "Don't use < or >.",
  directorContactsLong: `These numbers are too long together (max ${DIRECTOR_CONTACT_MAX} characters).`,
  currentRequired: "Enter your current password.",
  passwordShort: `Password must be at least ${PASSWORD_MIN} characters.`,
  passwordLong: "Password is too long (max 72 characters).",
  mismatch: "Passwords don't match.",
  sameAsCurrent: "Choose a new password that is different from your current one.",
  employeeNumber: "Don't use your employee number as your password.",
} as const;

const NAME = /^[\p{L}\p{M} .,'’-]+$/u;
const LETTER = /\p{L}/u;

/** Trim at isang espasyo lang sa pagitan (kapareho ng server) */
export function collapse(v: string | null | undefined): string {
  return (v ?? "").replace(/\u00A0/g, " ").trim().replace(/\s+/g, " ");
}

/** null = ayos */
export function nameError(raw: string): string | null {
  const v = collapse(raw);
  if (!v) return MSG.nameRequired;
  if (v.length < NAME_MIN) return MSG.nameShort;
  if (v.length > NAME_MAX) return MSG.nameLong;
  if (!NAME.test(v) || !LETTER.test(v)) return MSG.nameChars;
  return null;
}

/** null = ayos */
export function positionError(raw: string): string | null {
  const v = collapse(raw);
  if (v.includes("<") || v.includes(">")) return MSG.noAngle;
  if (v.length > POSITION_MAX) return MSG.positionLong;
  return null;
}

/** Ang form ng "Your details" (ang contacts ay listahan ng kahon) */
export interface StaffDetailsForm {
  fullname: string;
  contacts: string[];
  position: string;
}

/** Pagsusuri ng "Your details" bago ipadala (kapareho ng server) */
export function validateStaffDetails(f: StaffDetailsForm, withPosition: boolean, director: boolean) {
  const e: Partial<Record<keyof StaffDetailsForm, string>> = {};
  const n = nameError(f.fullname);
  if (n) e.fullname = n;
  const c = checkContacts(f.contacts);
  const contactProblem = c.tooMany ?? Object.values(c.errors)[0] ?? (director ? directorContactsError(c.values) : null);
  if (contactProblem) e.contacts = contactProblem;
  if (withPosition) {
    const p = positionError(f.position);
    if (p) e.position = p;
  }
  return e;
}

/** Ang mga numero ng director ay sa iisang column (isa bawat linya) */
export function directorContactsError(list: string[]): string | null {
  return list.join("\n").length > DIRECTOR_CONTACT_MAX ? MSG.directorContactsLong : null;
}

export interface PasswordForm {
  currentPassword: string;
  newPassword: string;
  confirmPassword: string;
}

/**
 * Pagsusuri bago ipadala. Ang tamang current password ay ang server lang ang nakakaalam;
 * employeeNumber = bawal na password (coordinator lang).
 */
export function passwordErrors(f: PasswordForm, employeeNumber?: string | null): Partial<Record<keyof PasswordForm, string>> {
  const e: Partial<Record<keyof PasswordForm, string>> = {};
  if (!f.currentPassword) e.currentPassword = MSG.currentRequired;
  if (f.newPassword.length < PASSWORD_MIN) e.newPassword = MSG.passwordShort;
  else if (new TextEncoder().encode(f.newPassword).length > PASSWORD_MAX_BYTES) e.newPassword = MSG.passwordLong;
  else if (employeeNumber && f.newPassword.trim().toLowerCase() === employeeNumber.trim().toLowerCase()) e.newPassword = MSG.employeeNumber;
  else if (f.currentPassword && f.newPassword === f.currentPassword) e.newPassword = MSG.sameAsCurrent;
  if (!e.newPassword && f.confirmPassword !== f.newPassword) e.confirmPassword = MSG.mismatch;
  return e;
}

/** Ang nakikitang pangalan ng role: "Director", hindi kailanman "Admin" */
export type StaffRole = "Coordinator" | "Director";

export interface CoordinatorProfile {
  fullname: string;
  email: string;
  role: StaffRole;
  employeeNumber: string | null;
  professionalTitles: string | null;
  programName: string | null;
  programAbbreviation: string | null;
  collegeName: string | null;
  canEditSkills: boolean;
  contacts: string[];
  position: string | null;
}

export interface DirectorProfile {
  fullname: string;
  email: string;
  role: StaffRole;
  contacts: string[];
}

/** Ang Profile page ayon sa role sa device ("ADMIN" = director) */
export function profileKind(role: string | null | undefined): "student" | "coordinator" | "director" | "none" {
  switch ((role ?? "").toUpperCase()) {
    case "STUDENT": return "student";
    case "COORDINATOR":
    case "STAFF": return "coordinator";
    case "ADMIN":
    case "DIRECTOR": return "director";
    default: return "none";
  }
}
