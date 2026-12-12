import { STATUS_CONFIG } from "@/components/tracking/statusConfig";
import { NotRequiredCell } from "@/components/tracking/NotRequiredCell";
import { formatStudentName } from "@/components/tracking/StudentColumns";
import { cn } from "@/lib/utils";
import type { ReactNode } from "react";
import type { TrackingRequirement, TrackingStatus, TrackingStudent } from "@/types/tracking";

interface Props {
  students: TrackingStudent[];
  requirements: TrackingRequirement[];
  /** Numero ng una sa listahan (para tugma sa table) */
  offset: number;
  onReview: (student: TrackingStudent, requirement: TrackingRequirement) => void;
  /** Ipinapakita kapag walang student (hal. walang tumugma sa filter) */
  empty?: ReactNode;
}

/**
 * Tracking sa phone: isang card bawat student (pangalan, status, company) at ang mga requirement bilang
 * mga pill na naii-scroll pakanan. Ang pagpindot sa pill ay nagbubukas ng review, gaya ng cell sa table.
 */
export function TrackingCards({ students, requirements, offset, onReview, empty }: Props) {
  if (students.length === 0) {
    if (empty) return <>{empty}</>;
    return <p className="py-10 text-center text-sm text-muted-foreground">No students found.</p>;
  }
  return (
    <ul className="flex flex-col gap-2 p-2">
      {students.map((s, index) => (
        <li key={s.id} className="rounded-lg border bg-card p-3">
          <div className="flex items-start justify-between gap-2">
            <div className="min-w-0">
              <p className="text-sm font-semibold">
                <span className="mr-1.5 text-xs font-normal text-muted-foreground">{offset + index + 1}.</span>
                {formatStudentName(s)}
              </p>
              <p className="text-xs text-muted-foreground">
                {s.studentNumber}
                {/* Batch 16: Course code at Subject code, gaya ng table ("BSIT · C223-C224") */}
                {[s.subjectCode?.trim(), s.ojtSubjectCode?.trim()].filter(Boolean).map((v) => ` · ${v}`).join("")}
                {s.companyName ? ` · ${s.companyName}` : " · No company yet"}
              </p>
            </div>
            <span className="shrink-0 rounded-md border px-1.5 py-0.5 text-[11px] font-medium">{s.status}</span>
          </div>
          {requirements.length > 0 && (
            <div className="-mx-1 mt-2 flex snap-x gap-1.5 overflow-x-auto px-1 pb-1 [scrollbar-width:thin]">
              {requirements.map((r) => {
                const status: TrackingStatus = s.statuses[String(r.id)] ?? "ASSIGNED";
                const config = STATUS_CONFIG[status];
                // Batch 21: N/A (hindi para sa student)
                if (s.notRequired?.includes(r.id)) {
                  return (
                    <NotRequiredCell key={r.id} pill title={r.title} hasWork={status !== "ASSIGNED"}
                      onView={() => onReview(s, r)} />
                  );
                }
                return (
                  <button
                    key={r.id}
                    type="button"
                    onClick={() => onReview(s, r)}
                    aria-label={`${r.title}: ${config.label}. Open`}
                    className={cn(
                      "inline-flex h-11 max-w-[11rem] shrink-0 snap-start items-center gap-1.5 rounded-full border px-3 text-xs font-medium",
                      config.chipClass,
                    )}
                  >
                    <config.Icon className="h-3.5 w-3.5 shrink-0" />
                    <span className="truncate">{r.title}</span>
                  </button>
                );
              })}
            </div>
          )}
        </li>
      ))}
    </ul>
  );
}
