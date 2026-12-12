import { Link2 } from "lucide-react";
import { openExternalLink } from "@/lib/files";
import { notify } from "@/lib/notify";
import { isSignedCopyName } from "@/lib/evaluationForm";
import type { SubmissionFile } from "@/types/requirements";
import { FilePreviewInline } from "@/components/files/FilePreview";

interface Props {
  requirementId: number;
  files: SubmissionFile[];
}

/**
 * Ipinapakita ang signed copy sa tabi ng mga score (FilePreview: PDF, larawan, o simpleng view sa phone).
 * Ang signed copy ang nauuna; may Download at Open in new tab sa loob.
 */
export function SignedCopyViewer({ requirementId, files }: Props) {
  const documents = files.filter((f) => f.kind === "FILE");
  const links = files.filter((f) => f.kind === "LINK");
  const ordered = [...documents.filter((f) => isSignedCopyName(f.name)), ...documents.filter((f) => !isSignedCopyName(f.name))];

  return (
    <section aria-label="Signed copy" className="flex min-w-0 flex-col gap-2">
      <h3 className="text-sm font-medium">Signed copy</h3>
      <FilePreviewInline
        files={ordered.map((f) => ({
          name: f.name,
          path: `/coordinator/requirements/${requirementId}/submissions/${f.id}/file`,
        }))}
        emptyText="No signed copy has been uploaded yet."
        showFileName
      />
      {links.map((l) => (
        <button
          key={l.id}
          type="button"
          onClick={() => {
            if (!l.url || !openExternalLink(l.url)) notify.error("That link can't be opened.");
          }}
          className="inline-flex min-w-0 items-center gap-1.5 text-left text-sm text-primary underline"
        >
          <Link2 className="h-3.5 w-3.5 shrink-0" />
          <span className="truncate">{l.name}</span>
        </button>
      ))}
    </section>
  );
}
