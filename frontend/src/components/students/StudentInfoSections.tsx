import { contactsOf, joinContacts } from "@/lib/contactNumbers";
import type { ReactNode } from "react";
import { formatDeployed, formatLongDate } from "@/lib/dates";
import { cn } from "@/lib/utils";
import type { StudentDetail } from "@/types/students";

/** Isang label at halaga (— kapag wala) */
export function InfoItem({ label, value, wide }: { label: string; value: ReactNode; wide?: boolean }) {
  return (
    <div className={cn("flex min-w-0 flex-col gap-0.5", wide && "col-span-full")}>
      <dt className="text-xs text-muted-foreground">{label}</dt>
      <dd className="break-words text-sm">{value || <span className="text-muted-foreground">—</span>}</dd>
    </div>
  );
}

export function InfoSection({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="border-t pt-4">
      <h3 className="mb-3 text-sm font-semibold">{title}</h3>
      <dl className="grid grid-cols-1 gap-x-4 gap-y-3 min-[400px]:grid-cols-2">{children}</dl>
    </section>
  );
}

/** Company at training ng student (iisa para sa Students drawer at sa Student summary) */
export function PlacementSections({ d, deployedExtra }: { d: StudentDetail; deployedExtra?: ReactNode }) {
  const hours =
    d.trainingDuration != null
      ? `${d.renderedHours ?? 0} / ${d.trainingDuration}`
      : d.renderedHours != null
        ? String(d.renderedHours)
        : null;
  return (
    <>
      <InfoSection title="Placement">
        <InfoItem label="Status" value={d.student.status} />
        <InfoItem label="MOA" value={d.moaStatus} />
        <InfoItem label="Company" value={d.student.companyName} />
        <InfoItem label="Department" value={d.student.departmentName} />
        <InfoItem label="Supervisor" value={d.supervisorName} />
        <InfoItem label="Position" value={d.supervisorPosition} />
        <InfoItem label="Company address" value={d.companyAddress} wide />
      </InfoSection>

      <InfoSection title="Training">
        <InfoItem
          label="Deployed"
          value={
            d.deployedAt || d.deployedDate ? (
              <span className="inline-flex flex-wrap items-center gap-x-2">
                {formatDeployed(d.deployedAt ?? d.deployedDate)}
                {deployedExtra}
              </span>
            ) : null
          }
        />
        <InfoItem label="Started" value={d.startTrainingDate ? formatLongDate(d.startTrainingDate.slice(0, 10)) : null} />
        <InfoItem label="End of training" value={d.endTrainingDate ? formatLongDate(d.endTrainingDate.slice(0, 10)) : null} />
        <InfoItem label="Completed" value={d.completedDate ? formatLongDate(d.completedDate.slice(0, 10)) : null} />
        <InfoItem label="Hours" value={hours} />
        <InfoItem label="Employability" value={d.employabilityLevel} />
      </InfoSection>
    </>
  );
}

/** Personal at contact na impormasyon, read-only (Student summary) */
export function PersonalSectionsReadOnly({ d }: { d: StudentDetail }) {
  const s = d.student;
  return (
    <>
      <InfoSection title="Student info">
        <InfoItem label="Student ID" value={s.studentNumber} />
        <InfoItem label="Course" value={s.subjectCode} />
        <InfoItem label="Subject code" value={s.ojtSubjectCode || null} />
        <InfoItem label="Last name" value={s.lastname} />
        <InfoItem label="First name" value={s.firstname} />
        <InfoItem label="Middle initial" value={s.middleInitial} />
        <InfoItem label="Sex at birth" value={s.gender} />
        <InfoItem label="Year" value={s.year} />
      </InfoSection>
      <InfoSection title="Contact and personal">
        <InfoItem label="Email" value={s.email ?? (s.registered ? null : "Not registered yet")} />
        <InfoItem label={contactsOf(s).length > 1 ? "Contact numbers" : "Contact"} value={joinContacts(contactsOf(s))} />
        <InfoItem label="Birthday" value={s.birthday ? formatLongDate(s.birthday.slice(0, 10)) : null} />
        <InfoItem label="Parent" value={d.parent} />
        <InfoItem label="Guardian" value={d.guardian} />
        <InfoItem label="Address" value={s.address} wide />
      </InfoSection>
    </>
  );
}
