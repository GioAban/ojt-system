import { Eye, FileText, Image as ImageIcon } from "lucide-react";
import { useFilePreview } from "@/hooks/useFilePreview";
import { Button } from "@/components/ui/button";

export interface AnnouncementFileItem {
  id: number;
  name: string;
  contentType: string;
  size: number;
  uploadedAt: string;
}

export function formatSize(bytes: number) {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`;
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
}

interface Props {
  /** "/coordinator/announcements" o "/student/announcements" */
  base: string;
  announcementId: number;
  files: AnnouncementFileItem[];
}

/** Listahan ng attachment; binubuksan sa bagong tab (may login token kaya blob ang gamit) */
/** Listahan ng attachment; bukas sa page (FilePreview), may Download sa loob */
export function AnnouncementFileList({ base, announcementId, files }: Props) {
  const preview = useFilePreview();

  if (files.length === 0) return null;

  const previewFiles = files.map((f) => ({
    name: f.name,
    path: `${base}/${announcementId}/files/${f.id}`,
    size: f.size,
    contentType: f.contentType,
  }));

  return (
    <ul className="mt-3 flex flex-col gap-2">
      {files.map((f) => (
        <li key={f.id} className="flex items-center gap-3 rounded-lg border p-2.5">
          <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-md bg-muted">
            {f.contentType.startsWith("image/") ? <ImageIcon className="h-4 w-4" /> : <FileText className="h-4 w-4" />}
          </span>
          <div className="min-w-0 flex-1">
            <p className="truncate text-sm font-medium" title={f.name}>{f.name}</p>
            <p className="text-xs text-muted-foreground">{formatSize(f.size)}</p>
          </div>
          <Button type="button" size="sm" variant="outline" onClick={() => preview.show(previewFiles, files.indexOf(f))}>
            <Eye className="h-3.5 w-3.5" /> View
          </Button>
        </li>
      ))}
      {preview.element}
    </ul>
  );
}
