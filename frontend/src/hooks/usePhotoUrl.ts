import { useEffect, useState } from "react";
import api from "@/lib/api";

/**
 * Batch 38: ang profile photo bilang object URL. Walang public o presigned na link: kinukuha ng axios (may Bearer
 * token) at ipinapakita bilang blob: URL. Hindi ito iniimbak para sa offline (blob, hindi JSON, kaya nilalaktawan ng
 * readCache); offline o 404 = null (initials ang ipinapakita). Ang cache ay bawat token, kaya hindi naghahalo ang
 * photo ng dalawang user sa iisang device.
 */
const cache = new Map<string, { version: string; url: Promise<string | null> }>();

/** Isang request lang bawat user (token), photo at version; ang lumang version ay nire-revoke. Naka-export para sa test. */
export function loadPhotoUrl(path: string, version: string): Promise<string | null> {
  const key = `${localStorage.getItem("token") ?? ""}|${path}`;
  const hit = cache.get(key);
  if (hit && hit.version === version) return hit.url;
  if (hit) void hit.url.then((u) => u && URL.revokeObjectURL(u));
  const url = api
    .get<Blob>(path, { params: { v: version }, responseType: "blob" })
    .then((r) => URL.createObjectURL(r.data))
    .catch(() => {
      cache.delete(key); // susubukan ulit sa susunod (hal. pagbalik online)
      return null;
    });
  cache.set(key, { version, url });
  return url;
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
