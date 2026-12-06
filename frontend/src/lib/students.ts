import { contactError } from "@/lib/company";
import type { StudentForm, StudentRow } from "@/types/students";

export const YEARS = [
  "1st Year",
  "2nd Year",
  "3rd Year",
  "4th Year",
  "5th Year",
] as const;
export const GENDERS = ["Male", "Female"] as const;

export const EMPTY_FORM: StudentForm = {
  studentNumber: "",
  lastname: "",
  firstname: "",
  middleInitial: "",
  gender: "",
  year: "",
  course: "",
};

const NUMBER = /^[A-Za-z0-9][A-Za-z0-9\-/]{2,49}$/;
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export function required(label: string) {
  return (v: string) => (v.trim() ? null : `${label} is required.`);
}

export function validNumber(v: string) {
  if (!v.trim()) return "Student number is required.";
  return NUMBER.test(v.trim())
    ? null
    : "Use letters, numbers, - or / (3 to 50 characters).";
}

export function validEmail(v: string) {
  if (!v.trim()) return "Email is required.";
  return EMAIL.test(v.trim()) ? null : "Enter a valid email.";
}

/** Contact number ng student: opsyonal, malayang teksto (puwedeng higit sa isang numero); haba lang ang tseke */
export function validOptionalPhone(v: string) {
  return contactError(v);
}

/**
 * Batch 16: Course code (hal. BSIT) at Subject code (hal. C223-C224). Opsyonal dito; kapareho ng backend
 * (StudentProfileService.validCourse / validSubjectCode). Ang server ang nagpapalaki ng titik.
 */
export const CODE_MAX = 50;
const COURSE_CODE = /^[A-Za-z0-9/\- ]+$/;
const SUBJECT_CODE = /^[A-Za-z0-9/\-,& ]+$/;

export function courseCodeError(v: string) {
  const t = v.trim();
  if (!t) return null;
  if (t.length > CODE_MAX) return `Course code is too long (max ${CODE_MAX} characters).`;
  return COURSE_CODE.test(t) ? null : "Course code can only have letters, numbers, -, / and spaces.";
}

export function subjectCodeError(v: string) {
  const t = v.trim();
  if (!t) return null;
  if (t.length > CODE_MAX) return `Subject code is too long (max ${CODE_MAX} characters).`;
  return SUBJECT_CODE.test(t) ? null : "Subject code can only have letters, numbers, -, /, commas, & and spaces.";
}

/** Nagbabalik ng error bawat field para sa add form */
export function validateForm(f: StudentForm): Partial<Record<keyof StudentForm, string>> {
  const e: Partial<Record<keyof StudentForm, string>> = {};
  const n = validNumber(f.studentNumber);
  if (n) e.studentNumber = n;
  if (!f.lastname.trim()) e.lastname = "Required.";
  if (!f.firstname.trim()) e.firstname = "Required.";
  if (!f.gender) e.gender = "Required.";
  return e;
}

export function fullName(s: Pick<StudentRow, "lastname" | "firstname" | "middleInitial">) {
  const mi = s.middleInitial ? ` ${s.middleInitial}.` : "";
  return `${s.lastname}, ${s.firstname}${mi}`;
}

/**
 * Batch 16: pansamantalang password = Student ID + unang letra ng FIRST name + unang letra ng LAST name, malalaking
 * titik (Ñ → N, walang tuldik). Kapareho ng backend DefaultPassword; para sa paliwanag lang, hindi para ipakita ang
 * password ng isang student.
 */
export function defaultPassword(studentNumber: string, lastname: string, firstname: string) {
  const fold = (v: string) => v.normalize("NFD").replace(/\p{Mn}/gu, "").toUpperCase();
  const initial = (v: string) => Array.from(fold(v)).find((c) => /\p{L}/u.test(c)) ?? "";
  return `${fold(studentNumber.trim())}${initial(firstname)}${initial(lastname)}`;
}

export const DEFAULT_PASSWORD_RULE =
  "Student ID + the first letter of the first name + the first letter of the last name, in capital letters " +
  "(example: 2021-00123 + Juan + Dela Cruz = 2021-00123JD).";
