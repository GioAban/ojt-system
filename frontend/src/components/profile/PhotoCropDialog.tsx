import { useCallback, useEffect, useRef, useState, type KeyboardEvent } from "react";
import Cropper from "react-easy-crop";
import "react-easy-crop/react-easy-crop.css";
import { Loader2, RotateCcw, RotateCw } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import {
  MAX_ZOOM, MIN_ZOOM, OWN_PHOTO_PATH, SAVE_FAILED, clampZoom, cropToJpeg, openImage, turn, type Area,
} from "@/lib/studentPhoto";
import { setOwnPhotoVersion } from "@/hooks/useOwnPhotoVersion";
import { Button } from "@/components/ui/button";
import { Dialog, DialogBody, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";

/**
 * Batch 38: "Adjust photo". Hiwalay na chunk (lazy): ang react-easy-crop at ang CSS nito ay kinukuha lang kapag
 * may piniling photo. Ilipat (drag o arrow keys), zoom (pinch, scroll, slider o + / −), rotate (90°). Ang ina-upload
 * ay ang na-crop at pinaliit na 1024×1024 na JPEG; ang orihinal ay hindi umaalis sa device.
 */
export default function PhotoCropDialog({ url, onClose, onSaved }: {
  /** blob: URL ng piniling photo (ang card ang gumagawa at nagre-revoke) */
  url: string;
  onClose: () => void;
  onSaved: (version: string | null) => void;
}) {
  const image = useRef<HTMLImageElement | null>(null);
  const [opening, setOpening] = useState(true);
  const [openError, setOpenError] = useState("");
  const [crop, setCrop] = useState({ x: 0, y: 0 });
  const [zoom, setZoom] = useState(1);
  const [rotation, setRotation] = useState(0);
  const area = useRef<Area | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    let live = true;
    openImage(url)
      .then((img) => { if (live) { image.current = img; setOpening(false); } })
      .catch((err: Error) => { if (live) { setOpenError(err.message); setOpening(false); } });
    return () => {
      live = false;
    };
  }, [url]);

  const onComplete = useCallback((_: Area, pixels: Area) => {
    area.current = pixels;
  }, []);

  function reset() {
    setCrop({ x: 0, y: 0 });
    setZoom(1);
    setRotation(0);
  }

  async function save() {
    if (!image.current || !area.current || saving) return;
    setSaving(true);
    setError("");
    try {
      const blob = await cropToJpeg(image.current, rotation, area.current);
      const form = new FormData();
      form.append("file", blob, "photo.jpg");
      const res = await api.post<{ photoVersion: string | null }>(OWN_PHOTO_PATH, form, { timeout: 120_000 });
      setOwnPhotoVersion(res.data.photoVersion);
      notify.success("Profile photo saved.");
      onSaved(res.data.photoVersion);
    } catch (err) {
      setError(getErrorMessage(err, SAVE_FAILED));
    } finally {
      setSaving(false);
    }
  }

  // + / − ay zoom (ang arrow keys ay galaw, sa crop area mismo)
  function onKeyDown(e: KeyboardEvent<HTMLDivElement>) {
    if (e.key === "+" || e.key === "=") { e.preventDefault(); setZoom((z) => clampZoom(z + 0.1)); }
    if (e.key === "-" || e.key === "_") { e.preventDefault(); setZoom((z) => clampZoom(z - 0.1)); }
  }

  const ready = !opening && !openError;

  return (
    <Dialog open onOpenChange={(o) => { if (!o && !saving) onClose(); }}>
      <DialogContent size="md">
        <DialogHeader>
          <DialogTitle>Adjust photo</DialogTitle>
          <DialogDescription>Drag to move, pinch or use the slider to zoom. Only the circle is saved.</DialogDescription>
        </DialogHeader>
        <DialogBody className="flex flex-col gap-4">
          {opening && (
            <div className="flex aspect-square w-full items-center justify-center rounded-lg bg-muted" aria-busy="true">
              <Loader2 className="h-6 w-6 animate-spin text-muted-foreground" aria-label="Opening photo" />
            </div>
          )}
          {openError && <p role="alert" className="text-sm text-destructive">{openError}</p>}
          {ready && (
            <>
              <div className="relative aspect-square w-full overflow-hidden rounded-lg bg-neutral-900" onKeyDown={onKeyDown}>
                <Cropper image={url} crop={crop} zoom={zoom} rotation={rotation} aspect={1} cropShape="round" showGrid={false}
                  minZoom={MIN_ZOOM} maxZoom={MAX_ZOOM} keyboardStep={10} disableAutomaticStylesInjection
                  onCropChange={setCrop} onZoomChange={(z) => setZoom(clampZoom(z))} onRotationChange={setRotation}
                  onCropComplete={onComplete}
                  cropperProps={{ role: "group", "aria-label": "Photo crop area. Use the arrow keys to move, plus and minus to zoom." }}
                  mediaProps={{ alt: "Your photo" }} />
              </div>
              <div className="flex flex-col gap-1.5">
                <label htmlFor="photo-zoom" className="text-sm font-medium">Zoom</label>
                <input id="photo-zoom" type="range" min={MIN_ZOOM} max={MAX_ZOOM} step={0.01} value={zoom} disabled={saving}
                  onChange={(e) => setZoom(clampZoom(Number(e.target.value)))}
                  className="h-11 w-full cursor-pointer accent-primary sm:h-6" />
              </div>
              <div className="flex flex-wrap gap-2">
                <Button type="button" variant="outline" size="sm" disabled={saving} onClick={() => setRotation((r) => turn(r, -90))}>
                  <RotateCcw className="h-4 w-4" /> Rotate left
                </Button>
                <Button type="button" variant="outline" size="sm" disabled={saving} onClick={() => setRotation((r) => turn(r, 90))}>
                  <RotateCw className="h-4 w-4" /> Rotate right
                </Button>
                <Button type="button" variant="ghost" size="sm" disabled={saving} onClick={reset}>Reset</Button>
              </div>
            </>
          )}
          <p className="text-xs text-muted-foreground">
            Don't upload a photo of someone else. Location and camera details are removed before it is saved.
          </p>
          {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
        </DialogBody>
        <DialogFooter>
          <Button type="button" variant="outline" disabled={saving} onClick={onClose}>Cancel</Button>
          <Button type="button" disabled={!ready || saving} onClick={() => void save()}>
            {saving ? <><Loader2 className="h-4 w-4 animate-spin" /> Saving photo…</> : "Save photo"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
