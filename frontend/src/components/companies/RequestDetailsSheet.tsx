import { useEffect, useState, type ReactNode } from "react";
import { natureLabel } from "@/lib/company";
import api from "@/lib/api";
import { formatDateTime, formatLongDate } from "@/lib/dates";
import { getErrorMessage } from "@/lib/errors";
import { moaInfo } from "@/lib/moa";
import type { CompanyRequestDetail, RequestDetailPerson } from "@/types/companyRequest";
import { DetailsField, DetailsSection, DetailsSheet } from "@/components/details/DetailsSheet";
import { MoaBadge } from "@/components/moa/MoaBadge";
import { SkillChips } from "@/components/skills/SkillChips";

const SOURCE: Record<string, string> = {
  student: "A student",
  company_link: "The company (company link)",
  coordinator: "You",
};

function person(prefix: string, p: RequestDetailPerson) {
  return (
    <>
      <DetailsField label={`${prefix}`} value={p.name} />
      <DetailsField label="Position" value={p.position} />
      <DetailsField label="Contact no." value={p.contactNumber} />
      <DetailsField label="Email" value={p.email && <span className="break-all">{p.email}</span>} />
    </>
  );
}

/**
 * Batch 14: lahat ng naka-save sa isang hiling (company, department, sino ang humiling, privacy), kasama ang
 * parehong Approve/Decline ng card. Kinukuha kapag binuksan, kaya laging pinakabago.
 */
export function RequestDetailsSheet({ departmentId, onClose, actions }: {
  departmentId: number | null;
  onClose: () => void;
  /** Ang mga aksiyon ng card (hal. Decline, Approve), para sa nakabukas na hiling */
  actions?: (detail: CompanyRequestDetail) => ReactNode;
}) {
  const [loaded, setLoaded] = useState<{ id: number; data: CompanyRequestDetail | null; error: string } | null>(null);

  useEffect(() => {
    if (departmentId === null) return;
    let cancelled = false;
    api.get<CompanyRequestDetail>(`/coordinator/company-requests/${departmentId}`)
      .then((res) => { if (!cancelled) setLoaded({ id: departmentId, data: res.data, error: "" }); })
      .catch((err) => {
        if (!cancelled) setLoaded({ id: departmentId, data: null, error: getErrorMessage(err, "Couldn't load this request.") });
      });
    return () => { cancelled = true; };
  }, [departmentId]);

  // Ang resulta lang ng kasalukuyang hiling (hindi ang naunang binuksan)
  const current = loaded && loaded.id === departmentId ? loaded : null;
  const d = current?.data ?? null;
  const error = current?.error ?? "";
  const moa = d ? moaInfo(d.department.moaExpiration, d.moaWarningDays, d.today) : null;

  return (
    <DetailsSheet
      open={departmentId !== null}
      onOpenChange={(o) => { if (!o) onClose(); }}
      title={d ? d.company.name : "Request details"}
      description={d ? `${d.department.name ?? "No department"} · ${d.company.newCompany ? "New company" : "New department in an existing company"}` : undefined}
      loading={!d && !error}
      error={error}
      actions={d && actions ? actions(d) : undefined}
    >
      {d && (
        <>
          <DetailsSection title="Request">
            <DetailsField label="Status" value={d.status[0].toUpperCase() + d.status.slice(1)} />
            <DetailsField label="Requested by" value={SOURCE[d.source] ?? d.source} />
            <DetailsField label="Submitted" value={d.submittedAt && formatDateTime(d.submittedAt)} />
            <DetailsField label="Reviewed" value={d.reviewedAt && formatDateTime(d.reviewedAt)} />
            {d.declineReason && <DetailsField label="Decline reason" value={d.declineReason} wide />}
          </DetailsSection>

          {d.requestedBy && (
            <DetailsSection title="Student">
              <DetailsField label="Name" value={d.requestedBy.name} />
              <DetailsField label="Student ID" value={d.requestedBy.studentNumber} />
              <DetailsField label="Course" value={d.requestedBy.section} />
              <DetailsField label="Placement status" value={d.requestedBy.status} />
              <DetailsField label="Current company" value={d.requestedBy.companyName} wide />
            </DetailsSection>
          )}

          <DetailsSection title="Company">
            <DetailsField label="Nature of business" value={natureLabel(d.company.nature)} />
            <DetailsField label="Company contact no." value={d.company.contactNumber} />
            <DetailsField label="Address" value={d.company.address} wide />
            <DetailsField label="Location" value={d.company.location} />
            <DetailsField label="Description" value={d.company.description} wide />
            <DetailsField label="Skills" wide
              value={d.company.skills.length > 0 && <SkillChips skills={d.company.skills} collapseAfter={12} />} />
            {d.company.otherDepartments.length > 0 && (
              <DetailsField label="Other departments" wide
                value={d.company.otherDepartments.map((o) => `${o.name} (${o.status})`).join(", ")} />
            )}
            {d.company.possibleDuplicates.length > 0 && (
              <DetailsField label="Possible duplicate of" wide
                value={d.company.possibleDuplicates.map((o) => `"${o.name}"`).join(", ")} />
            )}
          </DetailsSection>

          <DetailsSection title="Immediate supervisor">
            {person("Name", d.company.immediateSupervisor)}
            <DetailsField label="ID presented" value={d.company.idType} />
            <DetailsField label="ID number" value={d.company.idNumberMasked} />
          </DetailsSection>

          <DetailsSection title="Department">
            <DetailsField label="Department" value={d.department.name} />
            <DetailsField label="Slots" value={d.department.slots} />
            {person("Supervisor", d.department.supervisor)}
            <DetailsField label="MOA start" value={d.department.moaStart && formatLongDate(d.department.moaStart)} />
            <DetailsField label="MOA expiration" value={
              <span className="flex flex-col items-start gap-1">
                {d.department.moaExpiration ? formatLongDate(d.department.moaExpiration) : null}
                {moa && <MoaBadge info={moa} showValid />}
              </span>} />
            <DetailsField label="Signed MOA files" value={String(d.department.moaFiles)} />
          </DetailsSection>

          {(d.privacyConsentAt || d.supervisorShareConfirmedAt) && (
            <DetailsSection title="Data privacy">
              <DetailsField label="Agreed to the Data Privacy Notice"
                value={d.privacyConsentAt && `${formatDateTime(d.privacyConsentAt)}${d.privacyNoticeVersion ? ` (version ${d.privacyNoticeVersion})` : ""}`} />
              <DetailsField label="Confirmed the supervisor agreed to share details"
                value={d.supervisorShareConfirmedAt && formatDateTime(d.supervisorShareConfirmedAt)} />
            </DetailsSection>
          )}
        </>
      )}
    </DetailsSheet>
  );
}
