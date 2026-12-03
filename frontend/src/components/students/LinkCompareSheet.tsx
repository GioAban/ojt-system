import { useEffect, useState } from "react";
import { AlertTriangle, Check, Link2, X } from "lucide-react";
import api from "@/lib/api";
import { formatDateTime } from "@/lib/dates";
import { getErrorMessage } from "@/lib/errors";
import { cn } from "@/lib/utils";
import type { LinkCompare } from "@/types/students";
import { DetailsSheet } from "@/components/details/DetailsSheet";
import { Button } from "@/components/ui/button";

/**
 * Batch 14: side-by-side ng record na idinagdag ng coordinator at ng registration na may parehong Student ID.
 * Para lang sa coordinator; hindi kailanman nakikita ng nagre-register ang datos ng record.
 * "Verify and link" = iisang student (pinapanatili ang datos ng record; idinadagdag ang email at password/Google).
 */
export function LinkCompareSheet({ registrationId, busy, onClose, onLink, onReject }: {
  registrationId: number | null;
  busy: boolean;
  onClose: () => void;
  onLink: () => void;
  onReject: () => void;
}) {
  const [loaded, setLoaded] = useState<{ id: number; data: LinkCompare | null; error: string } | null>(null);

  useEffect(() => {
    if (registrationId === null) return;
    let cancelled = false;
    api.get<LinkCompare>(`/coordinator/student-management/registrations/${registrationId}/link-compare`)
      .then((res) => { if (!cancelled) setLoaded({ id: registrationId, data: res.data, error: "" }); })
      .catch((err) => {
        if (!cancelled) setLoaded({ id: registrationId, data: null, error: getErrorMessage(err, "Couldn't load the comparison.") });
      });
    return () => { cancelled = true; };
  }, [registrationId]);

  const current = loaded && loaded.id === registrationId ? loaded : null;
  const data = current?.data ?? null;
  const error = current?.error ?? "";

  const differs = data?.fields.filter((f) => f.differs && f.record && f.registration).length ?? 0;

  return (
    <DetailsSheet
      open={registrationId !== null}
      onOpenChange={(o) => { if (!o) onClose(); }}
      title="Link to your record?"
      description="This person registered with a Student ID you already added. Check that it's the same student."
      loading={!data && !error}
      error={error}
      actions={data && (
        <>
          <Button type="button" variant="outline" disabled={busy} onClick={onReject}>
            <X className="h-4 w-4" /> Reject
          </Button>
          <Button type="button" disabled={busy} onClick={onLink}>
            <Check className="h-4 w-4" /> {busy ? "Linking..." : "Verify and link"}
          </Button>
        </>
      )}
    >
      {data && (
        <>
          <p className={cn("flex items-start gap-2 rounded-lg border p-3 text-sm",
            data.match === "strong" ? "bg-muted/40" : "border-[var(--chart-3)]/60 bg-[var(--chart-3)]/10")}>
            {data.match === "strong"
              ? <><Link2 className="mt-0.5 h-4 w-4 shrink-0" aria-hidden /> Same Student ID and the same email you recorded.</>
              : <><AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden />
                Same Student ID, but the email {data.fields.find((f) => f.label === "Email")?.record ? "is different" : "wasn't in your record"}.
                Confirm it's the same student before linking.</>}
          </p>
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead>
                <tr className="border-b text-left text-xs text-muted-foreground">
                  <th scope="col" className="py-2 pr-2 font-medium">Field</th>
                  <th scope="col" className="py-2 pr-2 font-medium">Your record</th>
                  <th scope="col" className="py-2 font-medium">Registration</th>
                </tr>
              </thead>
              <tbody>
                {data.fields.map((f) => (
                  <tr key={f.label} className={cn("border-b last:border-0 align-top", f.differs && f.record && f.registration && "bg-[var(--chart-3)]/10")}>
                    <th scope="row" className="py-2 pr-2 text-left text-xs font-medium text-muted-foreground">{f.label}</th>
                    <td className="break-words py-2 pr-2">{f.record ?? <span className="text-muted-foreground">—</span>}</td>
                    <td className="break-words py-2">
                      {f.registration ?? <span className="text-muted-foreground">—</span>}
                      {f.differs && f.record && f.registration && <span className="sr-only"> (different)</span>}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <p className="text-xs text-muted-foreground">
            {differs > 0 ? `${differs} field${differs === 1 ? "" : "s"} differ (highlighted). ` : ""}
            Linking keeps your record's name, section and placement, and adds the email and sign-in from the registration.
            The student can then sign in. Record added {data.recordAddedAt ? formatDateTime(data.recordAddedAt) : "—"};
            registered {data.registeredAt ? formatDateTime(data.registeredAt) : "—"}
            {data.emailVerified ? " (email verified)" : ""}.
          </p>
        </>
      )}
    </DetailsSheet>
  );
}
