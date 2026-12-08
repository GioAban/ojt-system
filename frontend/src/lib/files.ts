export const ALLOWED_EXTENSIONS = [
  "pdf",
  "png",
  "jpg",
  "jpeg",
  "gif",
  "webp",
  "doc",
  "docx",
  "xls",
  "xlsx",
  "ppt",
  "pptx",
  "txt",
  "csv",
  "zip",
];
export const ACCEPT = ALLOWED_EXTENSIONS.map((e) => `.${e}`).join(",");
export const MAX_FILE_BYTES = 20 * 1024 * 1024;
export const MAX_FILES_PER_UPLOAD = 10;
export const MAX_ATTACHMENTS = 20;

export function extensionOf(name: string) {
  const dot = name.lastIndexOf(".");
  return dot < 0 ? "" : name.slice(dot + 1).toLowerCase();
}

export function formatFileSize(bytes: number | null | undefined) {
  if (bytes === null || bytes === undefined) return "";
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export function openExternalLink(url: string) {
  if (!/^https?:\/\//i.test(url)) return false;
  window.open(url, "_blank", "noopener,noreferrer");
  return true;
}

/**
 * Batch 31: sinusuri ang mga piniling file (uri, laki, doble, bilang). Ginagamit ng AttachmentPicker para sa
 * requirement attachments at sa mga file ng period, kaya pareho ang mga mensahe.
 */
export function pickFiles(
  list: ArrayLike<File>,
  picked: { name: string; size: number }[],
  room: number,
  limitText: string,
) {
  const problems: string[] = [];
  const accepted: File[] = [];
  for (const file of Array.from(list)) {
    if (!ALLOWED_EXTENSIONS.includes(extensionOf(file.name))) {
      problems.push(`"${file.name}" isn't an allowed file type.`);
    } else if (file.size > MAX_FILE_BYTES) {
      problems.push(`"${file.name}" is larger than 20 MB.`);
    } else if (
      picked.some((f) => f.name === file.name && f.size === file.size) ||
      accepted.some((f) => f.name === file.name && f.size === file.size)
    ) {
      // nakapili na ito
    } else {
      accepted.push(file);
    }
  }
  const free = Math.max(0, room);
  if (accepted.length > free) problems.push(limitText);
  return { accepted: accepted.slice(0, free), problems };
}

/** Porsiyento ng upload (axios onUploadProgress); null kapag hindi alam ang laki */
export function uploadPercent(loaded: number, total: number | undefined) {
  if (!total || total <= 0) return null;
  return Math.max(0, Math.min(100, Math.round((loaded / total) * 100)));
}
