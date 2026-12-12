import { useState, type ReactNode } from "react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { coordinatorPhotoPath, initialsOf } from "@/lib/studentPhoto";
import { ARCHIVED_TOOLTIP } from "@/lib/archivedSemester";
import { usePhotoUrl } from "@/hooks/usePhotoUrl";
import { useSemesterReadOnly } from "@/hooks/useSemesterReadOnly";
import { useConnection } from "@/offline/connection";
import { PhotoAvatar } from "@/components/profile/PhotoAvatar";
import { ViewablePhoto } from "@/components/students/StudentPhotoViewer";
import { ConfirmDialog } from "@/components/ConfirmDialog";

/**
 * Batch 38: ang photo ng student para sa coordinator (initials kapag wala). Ang coordinator ay puwedeng mag-ALIS
 * ng hindi angkop na photo (naitatala sa Account history); hindi siya nag-a-upload para sa student.
 * Kapag may photo, button ito na nagbubukas ng mas malaking photo. Walang request kapag null ang photoVersion.
 * `fallback`: ang sariling initials ng screen (hal. may kulay sa Submissions); kung wala, ang abuhing initials.
 */
export function StudentPhotoAvatar({ studentId, firstname, lastname, name, photoVersion, className = "h-14 w-14 text-lg", fallback }: {
  studentId: number;
  firstname: string;
  lastname: string;
  /** Ang buong pangalan, para sa "Photo of …" */
  name: string;
  photoVersion: string | null | undefined;
  className?: string;
  fallback?: ReactNode;
}) {
  const url = usePhotoUrl(photoVersion ? coordinatorPhotoPath(studentId) : null, photoVersion ?? null);
  if (url) return <ViewablePhoto url={url} name={name} className={className} />;
  return fallback ?? <PhotoAvatar url={null} initials={initialsOf(firstname, lastname)} className={className} />;
}

export function RemoveStudentPhoto({ studentId, onRemoved }: { studentId: number; onRemoved: () => void }) {
  const [asking, setAsking] = useState(false);
  const [busy, setBusy] = useState(false);
  const { readOnly } = useSemesterReadOnly();
  const { online } = useConnection();

  async function remove() {
    setBusy(true);
    try {
      await api.delete(coordinatorPhotoPath(studentId));
      notify.success("Profile photo removed.");
      setAsking(false);
      onRemoved();
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't remove the photo. Try again."));
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <button type="button" disabled={readOnly || !online} title={readOnly ? ARCHIVED_TOOLTIP : undefined}
        onClick={() => setAsking(true)}
        className="self-start text-xs font-medium text-muted-foreground underline-offset-2 hover:underline disabled:opacity-50 pointer-coarse:py-2">
        Remove photo
      </button>
      <ConfirmDialog open={asking} title="Remove this student's profile photo?" confirmLabel="Remove photo" destructive loading={busy}
        description="Use this for a photo that isn't appropriate. Their initials will show instead, and it is recorded in Account history. The student can add a new photo."
        onConfirm={() => void remove()} onCancel={() => setAsking(false)} />
    </>
  );
}
