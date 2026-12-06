import { courseLine } from "@/lib/courseLine";
import { useEffect, useState, type ReactNode } from "react";
import { Link } from "react-router-dom";
import { ArrowRight } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { fullName } from "@/lib/students";
import { trackingHref, trackingTabFor } from "@/lib/trackingLink";
import type { StudentDetail } from "@/types/students";
import { AccountStateBadge } from "@/components/students/AccountStateBadge";
import { CompanyHistory } from "@/components/students/CompanyHistory";
import { StudentCompliance } from "@/components/students/StudentCompliance";
import { PersonalSectionsReadOnly, PlacementSections } from "@/components/students/StudentInfoSections";
import { buttonVariants } from "@/components/ui/button";
import { Sheet, SheetContent, SheetDescription, SheetFooter, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { Skeleton } from "@/components/ui/skeleton";

interface Props {
  /** null = sarado */
  studentId: number | null;
  onClose: () => void;
  /** Ipakita ang "Open in Tracking" (wala kapag nasa Tracking na) */
  showTrackingLink?: boolean;
  /** Batch 14: ang pinanggalingan (hal. ang application na sinusuri), ipinapakita sa itaas */
  context?: ReactNode;
  /** Batch 14: ang mga aksiyon ng card (hal. Decline, Accept & deploy), sa ibaba */
  actions?: ReactNode;
}

/**
 * Buod ng isang student, read-only: progreso, company, training, personal at kasaysayan ng company.
 * Iisa para sa Applicants (Companies), Registrations, Deployed students, Company information at Tracking.
 */
export function StudentSummarySheet({ studentId, onClose, showTrackingLink = true, context, actions }: Props) {
  const [detail, setDetail] = useState<{ id: number; data: StudentDetail | null; error: string } | null>(null);

  useEffect(() => {
    if (studentId === null) return;
    let cancelled = false;
    api
      .get<StudentDetail>(`/coordinator/student-management/${studentId}`)
      .then((res) => {
        if (!cancelled) setDetail({ id: studentId, data: res.data, error: "" });
      })
      .catch((err) => {
        if (!cancelled) setDetail({ id: studentId, data: null, error: getErrorMessage(err, "Couldn't load the student.") });
      });
    return () => {
      cancelled = true;
    };
  }, [studentId]);

  const current = detail && detail.id === studentId ? detail : null;
  const d = current?.data ?? null;

  return (
    <Sheet open={studentId !== null} onOpenChange={(o) => !o && onClose()}>
      <SheetContent className="w-full overflow-y-auto sm:max-w-md">
        <SheetHeader>
          <SheetTitle className="flex flex-wrap items-center gap-2">
            {d ? fullName(d.student) : "Student"}
            {d?.record && <AccountStateBadge state={d.record.accountState} />}
          </SheetTitle>
          <SheetDescription>
            {d ? [d.student.studentNumber, courseLine(d.student), d.student.status].filter(Boolean).join(" · ") : "Student summary"}
          </SheetDescription>
          {d && showTrackingLink && (
            <Link
              to={trackingHref(d.student, trackingTabFor(d.student.status))}
              className={buttonVariants({ size: "sm", className: "mt-2 w-fit" })}
            >
              Open in Tracking <ArrowRight className="h-4 w-4" />
            </Link>
          )}
        </SheetHeader>

        <div className="flex flex-col gap-4 px-4 pb-6">
          {context}
          {!current && (
            <div className="flex flex-col gap-3" aria-busy="true">
              <Skeleton className="h-24 w-full" />
              <Skeleton className="h-24 w-full" />
            </div>
          )}
          {current?.error && <p className="text-sm text-destructive">{current.error}</p>}
          {d && studentId !== null && (
            <>
              <section>
                <h3 className="mb-3 text-sm font-semibold">Progress</h3>
                <StudentCompliance studentId={studentId} />
              </section>
              <PlacementSections d={d} />
              <PersonalSectionsReadOnly d={d} />
              <CompanyHistory key={`history-${studentId}`} studentId={studentId} />
            </>
          )}
        </div>
        {actions && (
          <SheetFooter className="sticky bottom-0 flex-row flex-wrap justify-end gap-2 border-t bg-background p-4">
            {actions}
          </SheetFooter>
        )}
      </SheetContent>
    </Sheet>
  );
}
