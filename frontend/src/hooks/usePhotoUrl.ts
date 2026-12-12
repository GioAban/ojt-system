import { useCallback, useEffect, useState } from "react";
import api from "@/lib/api";

/**
 * Batch 38: ang profile photo bilang object URL. Walang public o presigned na link: kinukuha ng axios (may Bearer
 * token) at ipinapakita bilang blob: URL. Hindi ito iniimbak para sa offline (blob, hindi JSON, kaya nilalaktawan ng
 * readCache); offline o 404 = null (initials ang ipinapakita). Ang cache ay bawat token, kaya hindi naghahalo ang
 * photo ng dalawang user sa iisang device.
 *
 * Proteksyon sa server (1 GB RAM) para sa mga listahan: hanggang MAX_PARALLEL na request lang nang sabay sa buong page
 * (iisang pila), isang request bawat student at version, at ang pumalya ay sinusubukan ulit pagkatapos lang ng
 * RETRY_AFTER_MS (hindi paulit-ulit).
 */
const cache = new Map<string, { version: string; url: Promise<string | null> }>();
/** Kailan huling pumalya (para hindi ulit-ulitin agad) */
const failedAt = new Map<string, { version: string; at: number }>();

export const MAX_PARALLEL = 4;
export const RETRY_AFTER_MS = 30_000;
/** Ilang pixel bago lumitaw ang hanay sa screen ay kinukuha na ang photo */
export const LAZY_MARGIN = "200px";

// ---- Ang pila: hanggang MAX_PARALLEL na request nang sabay
let running = 0;
const waiting: (() => void)[] = [];

function queued<T>(task: () => Promise<T>): Promise<T> {
  return new Promise<T>((resolve, reject) => {
    const start = () => {
      running++;
      task().then(resolve, reject).finally(() => {
        running--;
        waiting.shift()?.();
      });
    };
    if (running < MAX_PARALLEL) start();
    else waiting.push(start);
  });
}

/** Para sa test: ilan ang tumatakbo at naghihintay */
export function photoQueueState() {
  return { running, waiting: waiting.length };
}

/**
 * Isang request lang bawat user (token), photo at version; ang lumang version ay nire-revoke. Dumadaan sa pila.
 * Kapag pumalya: null (initials), at hindi sinusubukan ulit hanggang RETRY_AFTER_MS.
 */
export function loadPhotoUrl(path: string, version: string): Promise<string | null> {
  const key = `${localStorage.getItem("token") ?? ""}|${path}`;
  const hit = cache.get(key);
  if (hit && hit.version === version) return hit.url;
  const failed = failedAt.get(key);
  if (failed && failed.version === version && Date.now() - failed.at < RETRY_AFTER_MS) return Promise.resolve(null);
  if (hit) void hit.url.then((u) => u && URL.revokeObjectURL(u));
  const entry: { version: string; url: Promise<string | null> } = { version, url: Promise.resolve(null) };
  entry.url = queued(() => api.get<Blob>(path, { params: { v: version }, responseType: "blob" }))
    .then((r) => {
      failedAt.delete(key);
      return URL.createObjectURL(r.data);
    })
    .catch(() => {
      if (cache.get(key) === entry) cache.delete(key); // susubukan ulit mamaya (hal. pagbalik online)
      failedAt.set(key, { version, at: Date.now() });
      return null;
    });
  cache.set(key, entry);
  return entry.url;
}

/** Ang URL ng photo; null habang kinukuha, kapag wala (version null) o kapag hindi makuha */
export function usePhotoUrl(path: string | null, version: string | null | undefined): string | null {
  const [state, setState] = useState<{ key: string; url: string | null } | null>(null);
  const key = path && version ? `${path}|${version}` : null;

  useEffect(() => {
    if (!path || !version) return;
    let live = true;
    void loadPhotoUrl(path, version).then((url) => live && setState({ key: `${path}|${version}`, url }));
    return () => {
      live = false;
    };
  }, [path, version]);

  return key && state?.key === key ? state.url : null;
}

/**
 * Tinatawag ang onVisible tuwing papasok ang elemento sa screen (may LAZY_MARGIN). Walang IntersectionObserver
 * (lumang browser): itinuturing na nakikita agad. Ibinabalik ang pang-alis.
 */
export function observeVisible(el: Element, onVisible: () => void): () => void {
  if (typeof IntersectionObserver === "undefined") {
    onVisible();
    return () => {};
  }
  const io = new IntersectionObserver((entries) => {
    if (entries.some((e) => e.isIntersecting)) onVisible();
  }, { rootMargin: LAZY_MARGIN });
  io.observe(el);
  return () => io.disconnect();
}

/**
 * Para sa mga hanay at card ng listahan: kinukuha lang ang photo kapag nasa screen na ang elemento. Ang initials muna;
 * napapalitan ng photo kapag dumating. Kapag pumalya, sinusubukan ulit lang sa susunod na pagpasok sa screen
 * (pagkatapos ng RETRY_AFTER_MS). Walang request kapag null ang version.
 */
export function useLazyPhotoUrl(path: string | null, version: string | null | undefined) {
  const [el, setEl] = useState<Element | null>(null);
  const [seen, setSeen] = useState(0);
  const [state, setState] = useState<{ key: string; url: string | null } | null>(null);
  const key = path && version ? `${path}|${version}` : null;
  const loaded = key !== null && state?.key === key && state.url !== null;

  useEffect(() => {
    if (!el || !key || loaded) return;
    return observeVisible(el, () => setSeen((n) => n + 1));
  }, [el, key, loaded]);

  useEffect(() => {
    if (!path || !version || seen === 0) return;
    let live = true;
    void loadPhotoUrl(path, version).then((url) => live && setState({ key: `${path}|${version}`, url }));
    return () => {
      live = false;
    };
  }, [path, version, seen]);

  const ref = useCallback((node: Element | null) => setEl(node), []);
  return [ref, key && state?.key === key ? state.url : null] as const;
}
