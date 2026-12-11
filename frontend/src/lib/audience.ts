// Batch 21: "Who needs this?" ng requirement. Ang tuntunin ay nasa server (RequirementAudience);
// dito ay mga pangalan at maliit na tulong lang para sa screen.

export type Audience = "ALL" | "FEMALE" | "MALE";

export const AUDIENCE_OPTIONS: { value: Audience; label: string }[] = [
  { value: "ALL", label: "Everyone" },
  { value: "FEMALE", label: "Female students only" },
  { value: "MALE", label: "Male students only" },
];

/** Hindi kilala o wala (lumang server / lumang cache) = Everyone */
export function audienceOf(value: string | null | undefined): Audience {
  return value === "FEMALE" || value === "MALE" ? value : "ALL";
}

/** Badge: wala para sa Everyone */
export function audienceBadge(value: string | null | undefined): string | null {
  const a = audienceOf(value);
  return a === "FEMALE" ? "Female only" : a === "MALE" ? "Male only" : null;
}

/** "Applies to 18 of 40 students" */
export function appliesToText(applicable: number, total: number): string {
  return `Applies to ${applicable} of ${total} ${total === 1 ? "student" : "students"}`;
}

function students(n: number): string {
  return `${n} ${n === 1 ? "student" : "students"}`;
}

/** Paliwanag sa ilalim ng pagpipilian (ang bilang ay kapag alam na) */
export function audienceHint(a: Audience, applicable?: number, total?: number): string {
  if (a === "ALL") return "Every student sees it and is counted.";
  const who = a === "FEMALE" ? "female" : "male";
  const count = applicable !== undefined && total !== undefined ? ` ${applicable} of ${students(total)}.` : "";
  return `Only ${who} students will see it and be counted.${count}`;
}

/** Hindi kasarian ang alam: para lang sa Everyone */
export function noGenderText(n: number): string {
  return `${students(n)} ${n === 1 ? "has" : "have"} no sex at birth set, so ${n === 1 ? "it doesn't" : "they don't"} get this requirement.`;
}

/** Bilang mula sa /audience-preview */
export interface AudiencePreview {
  appliesTo: Audience;
  applicable: number;
  total: number;
  noGender: number;
  losing: number;
  gaining: number;
  filesKept: number;
}

/** Laman ng kumpirmasyon kapag binago ang "Who needs this?" (null = walang maaapektuhan, walang tanong) */
export function changeConfirmText(p: AudiencePreview): string | null {
  const parts: string[] = [];
  if (p.losing > 0) {
    parts.push(`${students(p.losing)} will no longer need this requirement.`);
    if (p.filesKept > 0) {
      parts.push(
        `${p.filesKept} of them already turned in work. Nothing is deleted: it stays, marked "Not required for this student".`,
      );
    } else {
      parts.push("Nothing is deleted.");
    }
  }
  if (p.gaining > 0) parts.push(`${students(p.gaining)} will now need this requirement.`);
  return parts.length ? parts.join(" ") : null;
}

export const NOT_REQUIRED = "Not required for this student";

/**
 * Ano ang ipapadala bilang appliesTo (undefined = huwag ipadala). Bagong requirement: Everyone ay hindi ipinapadala
 * (pareho sa dati ang request); edit: ipinapadala lang kapag binago.
 */
export function audienceToSend(isEdit: boolean, saved: Audience, chosen: Audience): Audience | undefined {
  if (isEdit) return chosen !== saved ? chosen : undefined;
  return chosen !== "ALL" ? chosen : undefined;
}

/**
 * Na-save ba talaga ang "Who needs this?". Ang server na mas luma kaysa sa app (hal. hindi pa na-restart) ay
 * tahimik na binabalewala ang appliesTo at sine-save para sa Everyone; ibinabalik ng bago ang appliesTo.
 */
export function audienceNotSaved(sent: Audience | undefined, returned: unknown): boolean {
  if (!sent) return false;
  return typeof returned !== "string" || returned.trim().toUpperCase() !== sent;
}

export const AUDIENCE_NOT_SAVED =
  `The server didn't save "Who needs this?", so for now every student sees this requirement. The server may still be updating. Wait a minute, then press Save again.`;

/** May requirement ba ang student na nasa status na ito, hindi kasama ang N/A (para sa filter at bilang) */
export function hasLiveStatus(
  statuses: Record<string, string>,
  notRequired: number[] | undefined,
  status: string,
): boolean {
  return Object.entries(statuses).some(([id, v]) => v === status && !(notRequired ?? []).includes(Number(id)));
}
