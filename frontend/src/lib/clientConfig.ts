import { API_BASE } from "@/lib/apiBase";

/**
 * Ang /api/public/client-config, isang beses kada pagbukas ng page. googleClientId = null kapag naka-off ang
 * "Continue with Google" (walang GOOGLE_CLIENT_ID sa server). Offline o error = naka-off din (walang button).
 */
export interface ClientConfig {
  serviceWorker: boolean;
  googleClientId: string | null;
}

const OFF: ClientConfig = { serviceWorker: true, googleClientId: null };
let pending: Promise<ClientConfig> | null = null;

export function getClientConfig(): Promise<ClientConfig> {
  if (!pending) {
    pending = load().then((c) => {
      // Huwag tandaan ang pagkabigo: susubukan ulit sa susunod na tawag
      if (c === OFF) pending = null;
      return c;
    });
  }
  return pending;
}

async function load(): Promise<ClientConfig> {
  const controller = new AbortController();
  const timer = window.setTimeout(() => controller.abort(), 5000);
  try {
    const res = await fetch(`${API_BASE}/public/client-config`, { cache: "no-store", signal: controller.signal });
    if (!res.ok) return OFF;
    const data = (await res.json()) as Partial<ClientConfig>;
    const id = typeof data.googleClientId === "string" && data.googleClientId.trim() ? data.googleClientId.trim() : null;
    return { serviceWorker: data.serviceWorker !== false, googleClientId: id };
  } catch {
    return OFF;
  } finally {
    window.clearTimeout(timer);
  }
}
