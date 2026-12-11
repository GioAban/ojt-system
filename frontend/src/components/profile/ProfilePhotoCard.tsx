import { Suspense, lazy, useRef, useState, type ChangeEvent } from "react";
import { Link } from "react-router-dom";
import { Camera, Loader2, Trash2 } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { OFFLINE, OWN_PHOTO_PATH, initialsOf, originalProblem } from "@/lib/studentPhoto";
import { ARCHIVED_TOOLTIP } from "@/lib/archivedSemester";
import { useOwnPhotoVersion, setOwnPhotoVersion } from "@/hooks/useOwnPhotoVersion";
import { usePhotoUrl } from "@/hooks/usePhotoUrl";
import { useSemesterReadOnly } from "@/hooks/useSemesterReadOnly";
import { useConnection } from "@/offline/connection";
import { PhotoAvatar } from "@/components/profile/PhotoAvatar";
import { ConfirmDialog } from "@/components/ConfirmDialog";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { PROFILE_LABELS } from "@/lib/profileLabels";

// Ang crop (react-easy-crop) ay hiwalay na chunk: kinukuha lang kapag may piniling photo
const PhotoCropDialog = lazy(() => import("@/components/profile/PhotoCropDialog"));

/**
 * Batch 38: ang opsyonal na profile photo sa Profile ng student: Upload, Change, Remove. Walang photo = initials,
 * gaya ng dati. Basa lang sa naka-archive na semester at kapag offline.
 */
export function ProfilePhotoCard({ firstname, lastname, photoVersion }: {
  firstname: string;
  lastname: string;
  photoVersion: string | null | undefined;
}) {
  const version = useOwnPhotoVersion(photoVersion ?? null);
  const url = usePhotoUrl(OWN_PHOTO_PATH, version);
  const { readOnly } = useSemesterReadOnly();
  const { online } = useConnection();
  const input = useRef<HTMLInputElement>(null);
  // Ang piniling photo bilang blob: URL (ginagawa dito sa event, binubura pagsara ng dialog)
  const [picked, setPicked] = useState<string | null>(null);
  const [problem, setProblem] = useState("");
  const [asking, setAsking] = useState(false);
  const [removing, setRemoving] = useState(false);
  const locked = readOnly || !online;
  const why = readOnly ? ARCHIVED_TOOLTIP : !online ? OFFLINE : undefined;
  const name = `${firstname} ${lastname}`.trim();

  function choose(e: ChangeEvent<HTMLInputElement>) {
    const f = e.target.files?.[0] ?? null;
    e.target.value = ""; // puwedeng piliin ulit ang parehong file
    if (!f) return;
    const p = originalProblem(f);
    setProblem(p ?? "");
    if (!p) setPicked(URL.createObjectURL(f));
  }

  function closeCrop() {
    if (picked) URL.revokeObjectURL(picked);
    setPicked(null);
  }

  async function remove() {
    setRemoving(true);
    try {
      await api.delete(OWN_PHOTO_PATH);
      setOwnPhotoVersion(null);
      notify.success("Profile photo removed.");
      setAsking(false);
    } catch (err) {
      notify.error(getErrorMessage(err, "Couldn't remove your photo. Try again."));
    } finally {
      setRemoving(false);
    }
  }

  return (
    <Card id="photo" className="scroll-mt-20">
      <CardHeader>
        <CardTitle className="text-base">{PROFILE_LABELS.photo}</CardTitle>
        <p className="text-xs text-muted-foreground">
          Optional. Only you and your coordinator can see it. <Link to="/privacy" className="underline underline-offset-2">Privacy notice</Link>
        </p>
      </CardHeader>
      <CardContent className="flex items-center gap-4">
        <PhotoAvatar url={url} initials={initialsOf(firstname, lastname)} label={version ? `Profile photo of ${name}` : `No profile photo. Initials of ${name}`}
          className="h-24 w-24 text-2xl" />
        <div className="flex min-w-0 flex-col items-start gap-2">
          <input ref={input} type="file" accept="image/*" className="sr-only" tabIndex={-1} aria-hidden onChange={choose} />
          <Button type="button" size="sm" disabled={locked} title={why} onClick={() => input.current?.click()}>
            <Camera className="h-4 w-4" /> {version ? "Change photo" : "Upload photo"}
          </Button>
          {version && (
            <Button type="button" size="sm" variant="ghost" disabled={locked} title={why} onClick={() => setAsking(true)}>
              <Trash2 className="h-4 w-4" /> Remove
            </Button>
          )}
          {!online && <p className="text-xs text-muted-foreground">{OFFLINE}</p>}
          {problem && <p role="alert" className="text-xs text-destructive">{problem}</p>}
        </div>
      </CardContent>

      {picked && (
        <Suspense fallback={<span className="sr-only" role="status"><Loader2 className="animate-spin" /> Opening photo…</span>}>
          <PhotoCropDialog key={picked} url={picked} onClose={closeCrop} onSaved={closeCrop} />
        </Suspense>
      )}
      <ConfirmDialog open={asking} title="Remove your profile photo?" confirmLabel="Remove photo" destructive loading={removing}
        description="Your initials will show instead. The photo is deleted." onConfirm={() => void remove()} onCancel={() => setAsking(false)} />
    </Card>
  );
}
