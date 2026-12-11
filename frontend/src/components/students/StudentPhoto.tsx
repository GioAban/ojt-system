import { useState } from "react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { coordinatorPhotoPath, initialsOf } from "@/lib/studentPhoto";
import { ARCHIVED_TOOLTIP } from "@/lib/archivedSemester";
import { usePhotoUrl } from "@/hooks/usePhotoUrl";
import { useSemesterReadOnly } from "@/hooks/useSemesterReadOnly";
import { useConnection } from "@/offline/connection";
import { PhotoAvatar } from "@/components/profile/PhotoAvatar";
import { ConfirmDialog } from "@/components/ConfirmDialog";

/**
 * Batch 38: ang photo ng student sa drawer ng coordinator (initials kapag wala). Ang coordinator ay puwedeng mag-ALIS
 * ng hindi angkop na photo (naitatala sa Account history); hindi siya nag-a-upload para sa student.
 */
export function StudentPhotoAvatar({ studentId, firstname, lastname, photoVersion }: {
  studentId: number;
  firstname: string;
  lastname: string;
  photoVersion: string | null | undefined;
}) {
  const url = usePhotoUrl(coordinatorPhotoPath(studentId), photoVersion ?? null);
  return <PhotoAvatar url={url} initials={initialsOf(firstname, lastname)} className="h-14 w-14 text-lg" />;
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
