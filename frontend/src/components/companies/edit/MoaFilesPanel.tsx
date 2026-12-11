import { useRef, useState } from "react";
import { Eye, FileText, Image as ImageIcon, Loader2, Trash2, Upload } from "lucide-react";
import api from "@/lib/api";
import { useFilePreview } from "@/hooks/useFilePreview";
import { formatLongDate } from "@/lib/dates";
import { getErrorMessage } from "@/lib/errors";
import { FILES_AT_ONCE, filesCountText } from "@/lib/companyEdit";
import { ACCEPT, MAX_PER_DEPARTMENT, MAX_PER_UPLOAD, formatSize, problemWith, typeLabel } from "@/lib/moaFiles";
import type { MoaFileItem } from "@/types/company";
import { Button } from "@/components/ui/button";
import { ConfirmDialog } from "@/components/ConfirmDialog";

interface MoaFilesPanelProps {
  /** null = hindi pa nai-save ang department */
  departmentId: number | null;
  label: string;
  files: MoaFileItem[];
  readOnly: boolean;
  /** Pagkatapos mag-upload o magbura: ang bagong listahan (para sa iba pang bahagi ng screen) */
  onFilesChange: (files: MoaFileItem[]) => void;
}

/**
 * Batch 37: ang signed MOA files sa loob ng Edit company. Agad na nag-a-upload at nagbubura (hindi sa Save), kaya
 * sinasabi iyon sa itaas; ang pagbura ay may tanong muna. Parehong tuntunin ng MOA files dialog (lib/moaFiles).
 */
export function MoaFilesPanel({ departmentId, label, files, readOnly, onFilesChange }: MoaFilesPanelProps) {
  const inputRef = useRef<HTMLInputElement>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [toDelete, setToDelete] = useState<MoaFileItem | null>(null);
  const preview = useFilePreview();
  const base = departmentId === null ? null : `/coordinator/companies/departments/${departmentId}/moa-files`;

  async function upload(list: FileList) {
    if (!base) return;
    setError("");
    const chosen = Array.from(list);
    const bad = chosen.map((f) => [f.name, problemWith(f)] as const).filter(([, p]) => p);
    if (bad.length > 0) return setError(`${bad[0][0]}: ${bad[0][1]}`);
    if (chosen.length > MAX_PER_UPLOAD) return setError(`You can upload up to ${MAX_PER_UPLOAD} files at a time.`);
    if (chosen.length > MAX_PER_DEPARTMENT - files.length) {
      return setError(`Only ${Math.max(0, MAX_PER_DEPARTMENT - files.length)} more file(s) fit here.`);
    }
    const form = new FormData();
    chosen.forEach((f) => form.append("files", f));
    setBusy(true);
    try {
      const res = await api.post<MoaFileItem[]>(base, form, { headers: { "Content-Type": "multipart/form-data" } });
      onFilesChange([...files, ...(res.data ?? [])]);
    } catch (err) {
      setError(getErrorMessage(err, "Failed to upload the files."));
    } finally {
      setBusy(false);
    }
  }

  async function remove(file: MoaFileItem) {
    if (!base) return;
    setBusy(true);
    setError("");
    try {
      await api.delete(`${base}/${file.id}`);
      onFilesChange(files.filter((f) => f.id !== file.id));
      setToDelete(null);
    } catch (err) {
      setError(getErrorMessage(err, "Couldn't delete the file."));
      setToDelete(null);
    } finally {
      setBusy(false);
    }
  }

  function open(file: MoaFileItem) {
    if (!base) return;
    preview.show(files.map((f) => ({ name: f.name, path: `${base}/${f.id}/file`, size: f.size, contentType: f.contentType })),
      Math.max(0, files.indexOf(file)), { title: `MOA files · ${label}` });
  }

  return (
    <div className="flex flex-col gap-2" data-moa-files="">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm font-medium">Signed MOA files <span className="font-normal text-muted-foreground">({filesCountText(files.length)})</span></p>
        {!readOnly && base && (
          <Button type="button" size="sm" variant="outline" className="pointer-coarse:h-11" disabled={busy}
            onClick={() => inputRef.current?.click()}>
            {busy ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Upload className="h-3.5 w-3.5" />}
            Upload files
          </Button>
        )}
      </div>
      {!readOnly && base && <p className="text-xs text-muted-foreground">{FILES_AT_ONCE}</p>}
      {!readOnly && !base && (
        <p className="text-xs text-muted-foreground">Save the department first to attach files.</p>
      )}

      {files.length > 0 && (
        <ul className="flex flex-col gap-2">
          {files.map((f) => (
            <li key={f.id} className="flex items-center gap-2 rounded-lg border p-2">
              <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-md bg-muted">
                {f.contentType.startsWith("image/") ? <ImageIcon className="h-4 w-4" /> : <FileText className="h-4 w-4" />}
              </span>
              <div className="min-w-0 flex-1">
                <p className="truncate text-sm font-medium" title={f.name}>{f.name}</p>
                <p className="text-xs text-muted-foreground">
                  {typeLabel(f)} · {formatSize(f.size)}{f.uploadedAt ? ` · ${formatLongDate(f.uploadedAt)}` : ""}
                </p>
              </div>
              <Button type="button" size="sm" variant="outline" className="pointer-coarse:h-11" onClick={() => open(f)}>
                <Eye className="h-3.5 w-3.5" /> View
              </Button>
              {!readOnly && (
                <Button type="button" size="icon" variant="ghost" className="text-destructive pointer-coarse:size-11"
                  aria-label={`Delete ${f.name}`} disabled={busy} onClick={() => setToDelete(f)}>
                  <Trash2 className="h-4 w-4" />
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
      {error && <p className="text-sm text-destructive">{error}</p>}

      <input ref={inputRef} type="file" multiple accept={ACCEPT} className="hidden"
        onChange={(e) => { if (e.target.files && e.target.files.length > 0) void upload(e.target.files); e.target.value = ""; }} />

      <ConfirmDialog
        open={toDelete !== null}
        title="Delete this signed MOA file?"
        description={toDelete ? `${toDelete.name} will be deleted now, even if you don't save the company. This can't be undone.` : ""}
        confirmLabel="Delete file"
        destructive
        loading={busy}
        onConfirm={() => { if (toDelete) void remove(toDelete); }}
        onCancel={() => setToDelete(null)}
      />
      {preview.element}
    </div>
  );
}
