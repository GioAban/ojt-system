import { useCallback, useEffect, useState } from "react";
import axios from "axios";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";

export interface FileBlobState {
  status: "idle" | "loading" | "ready" | "error" | "offline";
  url: string | null;
  type: string;
  size: number | null;
  /** 0–100 habang dina-download (null kapag hindi alam ang laki) */
  progress: number | null;
  error: string;
}

const IDLE: FileBlobState = { status: "idle", url: null, type: "", size: null, progress: null, error: "" };

async function blobError(err: unknown) {
  // Sa blob na request, nasa Blob ang mensahe ng server
  if (axios.isAxiosError(err) && err.response?.data instanceof Blob) {
    try {
      const text = (await err.response.data.text()).trim();
      if (text && text.length < 300 && !text.startsWith("<")) return text;
    } catch {
      // gamitin ang karaniwang mensahe
    }
  }
  return getErrorMessage(err, "Couldn't load the file.");
}

/**
 * Kinukuha ang file na nasa likod ng login bilang blob (para sa FilePreview). Isa lang ang nasa memory: binubura ang
 * blob URL kapag nagpalit ng file o isinara. Hindi ito sine-save offline (JSON lang ang offline cache).
 * enabled=false: hindi pa kinukuha (hal. malaking file sa phone na hindi pa pinapayagan).
 */
export function useFileBlob(path: string | null, enabled = true) {
  const [attempt, setAttempt] = useState(0);
  const key = path && enabled ? `${attempt}:${path}` : null;
  const [state, setState] = useState<FileBlobState & { key: string | null }>({ ...IDLE, key: null });
  const retry = useCallback(() => setAttempt((n) => n + 1), []);

  useEffect(() => {
    if (!key || !path) return;
    const controller = new AbortController();
    let created: string | null = null;
    api
      .get<Blob>(path, {
        responseType: "blob",
        signal: controller.signal,
        timeout: 5 * 60_000,
        onDownloadProgress: (e) => {
          if (!e.total) return;
          const progress = Math.round((e.loaded / e.total) * 100);
          setState((s) => (s.key === key ? { ...s, progress } : { ...IDLE, status: "loading", progress, key }));
        },
      })
      .then((res) => {
        created = URL.createObjectURL(res.data);
        setState({ status: "ready", url: created, type: res.data.type, size: res.data.size, progress: 100, error: "", key });
      })
      .catch(async (err) => {
        if (controller.signal.aborted) return;
        const offline = typeof navigator !== "undefined" && navigator.onLine === false;
        setState({ ...IDLE, status: offline ? "offline" : "error", error: await blobError(err), key });
      });
    return () => {
      controller.abort();
      if (created) URL.revokeObjectURL(created);
    };
  }, [key, path]);

  // Ang resulta ng ibang file o lumang pagsubok ay hindi ipinapakita
  let current: FileBlobState;
  if (!key) current = IDLE;
  else if (state.key === key) current = state;
  else if (typeof navigator !== "undefined" && navigator.onLine === false) current = { ...IDLE, status: "offline" };
  else current = { ...IDLE, status: "loading" };
  return { ...current, retry };
}
