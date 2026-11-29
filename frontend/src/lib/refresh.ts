import { useEffect, useRef } from "react";
import api from "@/lib/api";
import { createStore, useStore } from "@/offline/store";

/**
 * "Refresh" sa top nav: kinukuha ulit ang datos ng bukas na page nang hindi nire-reload ang buong page.
 * Nananatili ang tab, filter, scroll at bukas na dialog dahil hindi nire-remount ang page; ang mga load
 * effect lang ang tumatakbo ulit (may refreshKey sa dependencies, o tinatawag sa useOnRefresh).
 */

interface RefreshState {
  /** Tumataas sa bawat pindot ng Refresh */
  key: number;
  /** May mga request pa na sinimulan ng Refresh */
  refreshing: boolean;
}

export const refreshStore = createStore<RefreshState>({ key: 0, refreshing: false });

// Bilang ng tumatakbong API request, para malaman kung kailan tapos ang Refresh
let inflight = 0;
api.interceptors.request.use((config) => {
  inflight += 1;
  return config;
});
api.interceptors.response.use(
  (res) => {
    inflight = Math.max(0, inflight - 1);
    return res;
  },
  (err: unknown) => {
    inflight = Math.max(0, inflight - 1);
    return Promise.reject(err);
  },
);

const MIN_SPIN_MS = 400;
const MAX_WAIT_MS = 15_000;

export function refreshAll() {
  if (refreshStore.get().refreshing) return;
  refreshStore.set((s) => ({ key: s.key + 1, refreshing: true }));
  const started = Date.now();
  const check = () => {
    const elapsed = Date.now() - started;
    if ((inflight === 0 && elapsed >= MIN_SPIN_MS) || elapsed >= MAX_WAIT_MS) {
      refreshStore.set((s) => ({ ...s, refreshing: false }));
    } else {
      window.setTimeout(check, 100);
    }
  };
  // Hayaang magsimula muna ang mga request ng page
  window.setTimeout(check, 50);
}

export const useRefreshState = () => useStore(refreshStore);

/** Ilagay sa dependencies ng load effect (hindi sa key ng datos, para walang skeleton) */
export const useRefreshKey = () => useStore(refreshStore).key;

/** Tinatawag ang callback tuwing pinindot ang Refresh (hindi sa unang render) */
export function useOnRefresh(callback: () => void) {
  const key = useRefreshKey();
  const latest = useRef(callback);
  const seen = useRef(key);
  useEffect(() => {
    latest.current = callback;
  });
  useEffect(() => {
    if (key === seen.current) return;
    seen.current = key;
    latest.current();
  }, [key]);
}
