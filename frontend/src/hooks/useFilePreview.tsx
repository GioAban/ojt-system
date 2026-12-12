import { useState } from "react";
import { openExternalLink } from "@/lib/files";
import type { PreviewFile } from "@/lib/filePreview";
import { notify } from "@/lib/notify";
import { FilePreviewDialog } from "@/components/files/FilePreview";

/**
 * Para sa mga listahan ng file: `preview.show(files, i)` at ilagay ang `preview.element` sa page.
 * Ang link (http) ay diretsong binubuksan sa bagong tab.
 */
export function useFilePreview() {
  const [state, setState] = useState<{
    files: PreviewFile[]; index: number; title?: string; description?: string; showFileName?: boolean;
  } | null>(null);
  /** showFileName: ipakita ang pangalan ng file sa ilalim ng pamagat (mga screen ng coordinator) */
  function show(files: PreviewFile[], index = 0, options?: { title?: string; description?: string; showFileName?: boolean }) {
    const f = files[index];
    if (!f) return;
    if (f.url && !f.path) {
      if (!openExternalLink(f.url)) notify.error("That link can't be opened.");
      return;
    }
    // Ang mga file lang ang nasa preview; ang link ay may sariling button
    const onlyFiles = files.filter((x) => x.path);
    setState({ files: onlyFiles, index: Math.max(0, onlyFiles.indexOf(f)), ...options });
  }
  const element = state ? (
    <FilePreviewDialog
      files={state.files}
      index={state.index}
      title={state.title}
      description={state.description}
      {...(state.showFileName ? { showFileName: true } : {})}
      onIndexChange={(index) => setState((s) => (s ? { ...s, index } : s))}
      onClose={() => setState(null)}
    />
  ) : null;
  return { show, element };
}
