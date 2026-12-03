import { formatDateTime } from "@/lib/dates";
import type { RecordInfo } from "@/types/students";

/** Batch 14: saan galing ang record at kailan (para sa pananagutan sa datos) */
export function RecordSource({ record }: { record: RecordInfo }) {
  const lines: string[] = [];
  if (record.source === "COORDINATOR") {
    lines.push(`Added by ${record.encodedBy ?? "a coordinator"}${record.encodedAt ? ` on ${formatDateTime(record.encodedAt)}` : ""}`
      + (record.attestedAt ? ", confirmed from official school records" : ""));
  } else if (record.source === "REGISTRATION") {
    lines.push("Created when the student registered with your link");
  }
  if (record.registeredAt) lines.push(`Registered ${formatDateTime(record.registeredAt)}`);
  if (record.privacyAckAt) {
    lines.push(`Accepted the privacy notice ${formatDateTime(record.privacyAckAt)}${record.privacyAckVersion ? ` (version ${record.privacyAckVersion})` : ""}`);
  }
  if (lines.length === 0) return null;
  return (
    <ul className="mb-3 flex flex-col gap-0.5 text-xs text-muted-foreground">
      {lines.map((l) => <li key={l}>{l}.</li>)}
    </ul>
  );
}
