/**
 * Batch 25: ang name plate sa itaas ng Profile ng student.
 * Pangalan: "SURNAME, Given M. Jr." (hal. "ABAN, Giobet T."; "DELA CRUZ, Juan T. Jr.").
 */

export interface PlateNameParts {
  firstname?: string | null;
  lastname?: string | null;
  middleInitial?: string | null;
  /** Ipinapakita lang kapag walang pangalan */
  studentNumber?: string | null;
}

const SUFFIX = /^(jr|sr|ii|iii|iv|v)\.?$/i;

function words(value: string | null | undefined) {
  return (value ?? "").trim().replace(/,+$/, "").split(/\s+/).filter(Boolean);
}

function suffixText(raw: string) {
  const s = raw.replace(/\.$/, "").toLowerCase();
  return s === "jr" || s === "sr" ? s[0].toUpperCase() + s.slice(1) + "." : s.toUpperCase();
}

/** Inaalis ang suffix sa dulo (puwedeng may kuwit bago nito: "Cruz, Jr.") */
function takeSuffix(parts: string[]): string | null {
  if (parts.length < 2) return null;
  const last = parts[parts.length - 1];
  if (!SUFFIX.test(last)) return null;
  parts.pop();
  parts[parts.length - 1] = parts[parts.length - 1].replace(/,+$/, "");
  return suffixText(last);
}

/** "mary-ann" → "Mary-Ann", "o'neil" → "O'Neil"; ang halo-halong case ("McArthur") ay iniiwan */
function givenWord(word: string) {
  const letters = word.replace(/[^\p{L}]/gu, "");
  if (!letters) return word;
  const allLower = letters === letters.toLowerCase();
  const allUpper = letters === letters.toUpperCase();
  // Ang dalawang titik na naka-capital (hal. "JC") ay inisyal: iniiwan
  if (!allLower && !(allUpper && letters.length > 2)) return word;
  return word.toLowerCase().replace(/(^|[-'’])(\p{L})/gu, (_, sep: string, ch: string) => sep + ch.toUpperCase());
}

function initial(raw: string | null | undefined) {
  const v = (raw ?? "").trim().replace(/[.\s]+$/, "").toUpperCase();
  return v ? `${v}.` : "";
}

export function formatPlateName({ firstname, lastname, middleInitial, studentNumber }: PlateNameParts): string {
  const given = words(firstname);
  const sur = words(lastname);
  // Q3: ang suffix ay inilalagay pagkatapos ng middle initial, saan man ito na-type
  const suffix = takeSuffix(given) ?? takeSuffix(sur);

  const surname = sur.join(" ").toLocaleUpperCase("en-PH");
  const givenText = given.map(givenWord).join(" ");
  const tail = [givenText, initial(middleInitial), suffix ?? ""].filter(Boolean).join(" ");

  if (surname && tail) return `${surname}, ${tail}`;
  if (surname || tail) return surname || tail;
  return (studentNumber ?? "").trim();
}

export interface PlateSource extends PlateNameParts {
  details?: { middleInitial?: string | null } | null;
  plate?: { programName?: string | null; collegeName?: string | null } | null;
}

export interface PlateView {
  name: string;
  /** null: walang linya */
  collegeName: string | null;
  /** Naka-uppercase; null: walang linya */
  programName: string | null;
}

function line(value: string | null | undefined) {
  const v = (value ?? "").trim().replace(/\s+/g, " ");
  return v ? v : null;
}

export function plateView(p: PlateSource): PlateView {
  const program = line(p.plate?.programName);
  return {
    name: formatPlateName({
      firstname: p.firstname,
      lastname: p.lastname,
      middleInitial: p.middleInitial ?? p.details?.middleInitial,
      studentNumber: p.studentNumber,
    }),
    collegeName: line(p.plate?.collegeName),
    programName: program ? program.toLocaleUpperCase("en-PH") : null,
  };
}

/**
 * Laki ng pangalan sa plate, sa cqw (porsiyento ng lapad ng plate):
 * - isang linya habang kaya sa 4.6 cqw o higit pa (hanggang 7.6, ang laki sa sample);
 * - mas mahaba: dalawang linya, hanggang 6.0 cqw.
 * Ang CSS ay hindi bababa sa PLATE_NAME_MIN_PX (15 px). Batay sa ~0.58 em bawat titik ng Inter Black at
 * ~68 cqw na puwang para sa pangalan (sa kanan ng emblem).
 */
export const PLATE_NAME_MAX = 7.6;
export const PLATE_NAME_TWO_LINE_MAX = 6;
export const PLATE_NAME_MIN_PX = 15;
export function plateNameSize(name: string): number {
  const n = Math.max(1, name.trim().length);
  const oneLine = 68 / (0.58 * n);
  const size = oneLine >= 4.6
    ? Math.min(PLATE_NAME_MAX, oneLine)
    : Math.min(PLATE_NAME_TWO_LINE_MAX, (2 * 68 * 0.95) / (0.58 * n));
  return Math.round(size * 100) / 100;
}

/** Ang CSS na laki ng pangalan: ayon sa lapad ng plate, hindi bababa sa 15 px */
export function plateNameFontSize(name: string): string {
  return `max(${PLATE_NAME_MIN_PX}px, ${plateNameSize(name)}cqw)`;
}

export const PLATE_LOGO = "/logos/ucu-letterhead.png";
export const PLATE_LOGO_ALT = "Urdaneta City University logo";
