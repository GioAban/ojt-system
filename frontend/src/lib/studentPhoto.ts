/**
 * Batch 38: ang opsyonal na profile photo ng student. Ang orihinal na photo (mula sa camera o gallery) ay HINDI
 * ina-upload: sa browser ito binubuksan, kina-crop at pinaliliit (1024×1024 na JPEG), kaya ang EXIF at GPS nito ay
 * hindi umaalis sa device. Ang server pa rin ang may huling suri (laman, sukat) at gumagawa ng 512×512 na JPEG.
 */

/** Ang orihinal mula sa phone: malaki ang pinapayagan (sa browser lang ito binubuksan, hindi ina-upload) */
export const ORIGINAL_MAX_BYTES = 30 * 1024 * 1024;
/** Ang ina-upload (ang na-crop at pinaliit): pareho sa StudentPhotoImages.MAX_BYTES ng server */
export const UPLOAD_MAX_BYTES = 5 * 1024 * 1024;
/** Sukat ng ipinapadalang JPEG (ang server ang gagawa ng 512×512) */
export const OUTPUT_SIZE = 1024;
export const OUTPUT_QUALITY = 0.9;
export const MIN_ZOOM = 1;
export const MAX_ZOOM = 4;

export const ORIGINAL_TOO_LARGE = "This photo is too large to open. Choose one up to 30 MB.";
export const NOT_AN_IMAGE = "Choose a photo (JPG, PNG, WebP or HEIC).";
export const CANT_OPEN = "This photo type can't be opened here. Choose a JPG or PNG, or take a new photo.";
export const SAVE_FAILED = "Couldn't save your photo. Try again.";
export const OFFLINE = "You're offline. Connect to change your photo.";

/** Ang student mismo, at ang sa coordinator (404 kapag hindi niya student) */
export const OWN_PHOTO_PATH = "/student/profile/photo";
export const coordinatorPhotoPath = (studentId: number) => `/coordinator/student-management/${studentId}/photo`;

/** Ang avatar button at ang modal ng coordinator (para sa screen reader) */
export const viewPhotoLabel = (name: string) => `View photo of ${name}`;
export const photoOfLabel = (name: string) => `Photo of ${name}`;

const IMAGE_NAME = /\.(jpe?g|png|webp|heic|heif|gif|bmp|avif)$/i;

/** Bago buksan: uri at laki ng orihinal. Null kapag puwede. */
export function originalProblem(file: { name: string; type: string; size: number }): string | null {
  const looksLikeImage = file.type.startsWith("image/") || (file.type === "" && IMAGE_NAME.test(file.name));
  if (!looksLikeImage) return NOT_AN_IMAGE;
  if (file.size > ORIGINAL_MAX_BYTES) return ORIGINAL_TOO_LARGE;
  return null;
}

/** "Juan Dela Cruz" → "JC" (pangalan at apelyido) */
export function initialsOf(firstname: string | null | undefined, lastname: string | null | undefined) {
  const f = (firstname ?? "").trim()[0] ?? "";
  const l = (lastname ?? "").trim()[0] ?? "";
  return (f + l).toUpperCase() || "?";
}

/** 0, 90, 180, 270 lang (mga button na Rotate left/right) */
export function turn(rotation: number, by: 90 | -90) {
  return (((rotation + by) % 360) + 360) % 360;
}

export function clampZoom(z: number) {
  return Math.min(MAX_ZOOM, Math.max(MIN_ZOOM, Math.round(z * 100) / 100));
}

/** Ang sukat ng larawan pagkatapos i-rotate (ang bounding box) */
export function rotatedSize(width: number, height: number, rotation: number) {
  const rad = (rotation * Math.PI) / 180;
  return {
    width: Math.round(Math.abs(Math.cos(rad) * width) + Math.abs(Math.sin(rad) * height)),
    height: Math.round(Math.abs(Math.sin(rad) * width) + Math.abs(Math.cos(rad) * height)),
  };
}

export interface Area { x: number; y: number; width: number; height: number }

/**
 * Kung paano iguguhit ang napiling bahagi (croppedAreaPixels ng react-easy-crop, sa sukat ng naka-rotate na larawan)
 * sa isang out×out na canvas, nang walang malaking pansamantalang canvas (may limit ang canvas sa iPhone):
 * scale → translate → rotate → drawImage(img, drawX, drawY).
 */
export function drawPlan(natural: { width: number; height: number }, rotation: number, area: Area, out = OUTPUT_SIZE) {
  const box = rotatedSize(natural.width, natural.height, rotation);
  return {
    scale: out / area.width,
    translateX: box.width / 2 - area.x,
    translateY: box.height / 2 - area.y,
    radians: (rotation * Math.PI) / 180,
    drawX: -natural.width / 2,
    drawY: -natural.height / 2,
  };
}

/** Iginuguhit ang crop sa isang out×out na JPEG (puting background para sa transparent na PNG) */
export async function cropToJpeg(image: HTMLImageElement, rotation: number, area: Area): Promise<Blob> {
  for (const [size, quality] of [[OUTPUT_SIZE, OUTPUT_QUALITY], [OUTPUT_SIZE, 0.75], [768, 0.7]] as const) {
    const canvas = document.createElement("canvas");
    canvas.width = size;
    canvas.height = size;
    const ctx = canvas.getContext("2d");
    if (!ctx) throw new Error(CANT_OPEN);
    const plan = drawPlan({ width: image.naturalWidth, height: image.naturalHeight }, rotation, area, size);
    ctx.fillStyle = "#fff";
    ctx.fillRect(0, 0, size, size);
    ctx.imageSmoothingEnabled = true;
    ctx.imageSmoothingQuality = "high";
    ctx.scale(plan.scale, plan.scale);
    ctx.translate(plan.translateX, plan.translateY);
    ctx.rotate(plan.radians);
    ctx.drawImage(image, plan.drawX, plan.drawY);
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, "image/jpeg", quality));
    if (!blob) throw new Error(CANT_OPEN);
    if (blob.size <= UPLOAD_MAX_BYTES) return blob;
  }
  throw new Error(SAVE_FAILED);
}

/** Binubuksan ang orihinal (ang browser ang nag-aayos ng EXIF orientation); CANT_OPEN kapag hindi kaya (hal. HEIC sa PC) */
export function openImage(url: string): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.decoding = "async";
    img.onload = () => (img.naturalWidth > 0 ? resolve(img) : reject(new Error(CANT_OPEN)));
    img.onerror = () => reject(new Error(CANT_OPEN));
    img.src = url;
  });
}
