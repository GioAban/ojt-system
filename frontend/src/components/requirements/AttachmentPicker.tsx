import { useRef, useState, type ReactNode } from "react";
import { Link2, Upload } from "lucide-react";
import {
  ACCEPT,
  MAX_ATTACHMENTS,
  MAX_FILES_PER_UPLOAD,
  pickFiles,
} from "@/lib/files";
import { cn } from "@/lib/utils";
import type { MaterialItem, PendingLink } from "@/types/requirements";
import { MaterialChip } from "@/components/requirements/MaterialChip";
import { Progress } from "@/components/ui/progress";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

interface AttachmentPickerProps {
  existing: MaterialItem[];
  files: File[];
  links: PendingLink[];
  onFilesChange: (files: File[]) => void;
  onLinksChange: (links: PendingLink[]) => void;
  onRemoveExisting: (id: number) => void;
  onProblem: (message: string) => void;
  /** Batch 31: false = file lang (hal. mga file ng period) */
  allowLinks?: boolean;
  /** Batch 31: ang label sa itaas; null = wala */
  label?: ReactNode;
  /** Batch 31: pinakamarami sa kabuuan (default 20) */
  maxTotal?: number;
  limitText?: string;
  /** Batch 31: sariling ayos ng bawat file (hal. may title at uri) */
  renderExisting?: (m: MaterialItem, remove: () => void) => ReactNode;
  renderFile?: (f: File, remove: () => void) => ReactNode;
  /** Batch 31: porsiyento ng upload; undefined = walang upload */
  progress?: number | null;
  before?: ReactNode;
}

export function AttachmentPicker({
  existing,
  files,
  links,
  onFilesChange,
  onLinksChange,
  onRemoveExisting,
  onProblem,
  allowLinks = true,
  label,
  maxTotal = MAX_ATTACHMENTS,
  limitText,
  renderExisting,
  renderFile,
  progress,
  before,
}: AttachmentPickerProps) {
  const inputRef = useRef<HTMLInputElement>(null);
  const [dragging, setDragging] = useState(false);
  const [linkOpen, setLinkOpen] = useState(false);
  const [linkUrl, setLinkUrl] = useState("");
  const [linkName, setLinkName] = useState("");

  const total = existing.length + files.length + links.length;

  function addFiles(list: FileList | File[]) {
    const room = Math.min(MAX_FILES_PER_UPLOAD - files.length, maxTotal - total);
    const { accepted, problems } = pickFiles(
      list,
      files,
      room,
      limitText ??
        `You can add up to ${MAX_FILES_PER_UPLOAD} new files at a time, and ${maxTotal} attachments in total.`,
    );
    if (accepted.length > 0) onFilesChange([...files, ...accepted]);
    onProblem(problems.join(" "));
  }

  function addLink() {
    const url = linkUrl.trim();

    if (!/^https?:\/\/\S+$/i.test(url)) {
      onProblem("Enter a valid link that starts with http:// or https://");
      return;
    }
    if (total >= maxTotal) {
      onProblem(`A requirement can have up to ${maxTotal} attachments.`);
      return;
    }

    onLinksChange([...links, { url, name: linkName.trim() }]);
    setLinkUrl("");
    setLinkName("");
    setLinkOpen(false);
    onProblem("");
  }

  return (
    <div className="flex flex-col gap-2">
      {label === undefined ? (
        <Label>
          Attachments <span className="text-muted-foreground">(optional)</span>
        </Label>
      ) : (
        label
      )}

      <div
        onDragOver={(e) => {
          e.preventDefault();
          setDragging(true);
        }}
        onDragLeave={() => setDragging(false)}
        onDrop={(e) => {
          e.preventDefault();
          setDragging(false);
          if (e.dataTransfer.files.length > 0) addFiles(e.dataTransfer.files);
        }}
        className={cn(
          "flex flex-col gap-2 rounded-lg border border-dashed p-3 transition-colors",
          dragging && "border-primary bg-primary/5",
        )}
      >
        <div className="flex flex-wrap items-center gap-2">
          <Button
            type="button"
            variant="outline"
            size="sm"
            onClick={() => inputRef.current?.click()}
          >
            <Upload className="h-3.5 w-3.5" />
            Upload files
          </Button>
          {allowLinks && (
            <Button
              type="button"
              variant="outline"
              size="sm"
              onClick={() => setLinkOpen((v) => !v)}
            >
              <Link2 className="h-3.5 w-3.5" />
              Add link
            </Button>
          )}
          <span className="hidden text-xs text-muted-foreground sm:inline">
            or drop files here
          </span>
        </div>

        <input
          ref={inputRef}
          type="file"
          multiple
          accept={ACCEPT}
          className="hidden"
          onChange={(e) => {
            if (e.target.files) addFiles(e.target.files);
            e.target.value = "";
          }}
        />

        {allowLinks && linkOpen && (
          <div className="flex flex-col gap-2 rounded-md bg-muted/40 p-2 sm:flex-row">
            <Input
              placeholder="https://..."
              value={linkUrl}
              onChange={(e) => setLinkUrl(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter") {
                  e.preventDefault();
                  addLink();
                }
              }}
            />
            <Input
              placeholder="Name (optional)"
              value={linkName}
              onChange={(e) => setLinkName(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter") {
                  e.preventDefault();
                  addLink();
                }
              }}
            />
            <Button
              type="button"
              size="sm"
              className="shrink-0"
              onClick={addLink}
            >
              Add
            </Button>
          </div>
        )}

        <p className="text-xs text-muted-foreground">
          PDF, images, Word, Excel, PowerPoint, TXT, CSV, ZIP · up to 20 MB each
        </p>
      </div>

      {progress !== undefined && progress !== null && (
        <div className="flex flex-col gap-1" role="status">
          <Progress value={progress} aria-label={`Uploading files: ${progress}%`} />
          <span className="text-xs text-muted-foreground">Uploading files… {progress}%</span>
        </div>
      )}

      {before}

      {total > 0 && (
        <div className="flex flex-col gap-1.5">
          {existing.map((m) =>
            renderExisting ? (
              <div key={`m-${m.id}`}>{renderExisting(m, () => onRemoveExisting(m.id))}</div>
            ) : (
            <MaterialChip
              key={`m-${m.id}`}
              kind={m.kind}
              name={m.name}
              url={m.url}
              size={m.size}
              contentType={m.contentType}
              onRemove={() => onRemoveExisting(m.id)}
            />
            ),
          )}

          {files.map((f) =>
            renderFile ? (
              <div key={`f-${f.name}-${f.size}`}>
                {renderFile(f, () => onFilesChange(files.filter((x) => x !== f)))}
              </div>
            ) : (
            <MaterialChip
              key={`f-${f.name}-${f.size}`}
              kind="FILE"
              name={f.name}
              size={f.size}
              contentType={f.type}
              badge="New"
              onRemove={() => onFilesChange(files.filter((x) => x !== f))}
            />
            ),
          )}

          {links.map((l) => (
            <MaterialChip
              key={`l-${l.url}`}
              kind="LINK"
              name={l.name || l.url}
              url={l.url}
              badge="New"
              onRemove={() => onLinksChange(links.filter((x) => x !== l))}
            />
          ))}
        </div>
      )}
    </div>
  );
}
