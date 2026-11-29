import { useEffect, useRef } from "react";
import { API_BASE } from "@/lib/apiBase";
import { connection } from "@/offline/connection";
import { createStore, useStore } from "@/offline/store";

/**
 * Real-time na pahiwatig galing sa server (SSE sa /api/stream), hal. "may bagong abiso".
 * Pahiwatig lang: kinukuha ulit ng page ang datos sa karaniwang API, kaya iisa pa rin ang daan ng datos
 * (at ng offline cache). Kapag putol ang stream, ang dating polling ang sasalo.
 *
 * fetch() ang gamit (hindi EventSource) para maipadala ang token sa header at hindi sa URL.
 */

export interface StreamHint {
  type: string;
  scope?: string;
  id?: number;
}

/** connected = bukas ang stream ngayon (mas madalang ang polling) */
export const streamStore = createStore<{ connected: boolean }>({ connected: false });
export const useStreamConnected = () => useStore(streamStore).connected;

const HINT_EVENT = "practicum-stream-hint";
const MIN_DELAY_MS = 1000;
const MAX_DELAY_MS = 60_000;
/** Nakatagong tab nang ganito katagal: isinasara ang stream (nakakatipid ng baterya at ng server) */
const HIDDEN_CLOSE_MS = 5 * 60_000;
/** Kapag umabot nang ganito katagal ang stream, itinuturing na maayos (bumabalik sa maikling paghihintay) */
const HEALTHY_MS = 30_000;

let users = 0;
let stopTimer: number | undefined;
let controller: AbortController | null = null;
let retryTimer: number | undefined;
let hiddenTimer: number | undefined;
let delay = MIN_DELAY_MS;
/** Tinanggihan ang token (401/403): hindi na susubok hanggang magbago ang token */
let rejectedToken: string | null = null;
let unsubscribeConnection: (() => void) | null = null;

function token() {
  return localStorage.getItem("token");
}

function setConnected(connected: boolean) {
  streamStore.set((s) => (s.connected === connected ? s : { connected }));
}

/** Pagitan bago kumonekta ulit: dumodoble hanggang 60 s, may kaunting random para hindi sabay-sabay ang lahat */
function nextDelay() {
  const d = delay;
  delay = Math.min(MAX_DELAY_MS, delay * 2);
  return Math.round(d * (0.7 + Math.random() * 0.6));
}

function canConnect() {
  const t = token();
  return users > 0 && !!t && t !== rejectedToken && connection.get().online && document.visibilityState !== "hidden";
}

function scheduleRetry(ms: number) {
  window.clearTimeout(retryTimer);
  retryTimer = window.setTimeout(() => void connect(), ms);
}

function close() {
  window.clearTimeout(retryTimer);
  controller?.abort();
  controller = null;
  setConnected(false);
}

async function connect() {
  if (controller || !canConnect()) return;
  const t = token();
  const ac = new AbortController();
  controller = ac;
  const started = Date.now();
  try {
    const res = await fetch(`${API_BASE}/stream`, {
      headers: { Authorization: `Bearer ${t}`, Accept: "text/event-stream" },
      cache: "no-store",
      signal: ac.signal,
    });
    if (res.status === 401 || res.status === 403) {
      // Huwag paulit-ulit: hihintayin ang bagong login
      rejectedToken = t;
      return;
    }
    if (!res.ok || !res.body) throw new Error(`stream ${res.status}`);

    const reader = res.body.getReader();
    const decoder = new TextDecoder();
    let buffer = "";
    for (;;) {
      const { value, done } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      let cut = buffer.indexOf("\n\n");
      while (cut !== -1) {
        handleBlock(buffer.slice(0, cut));
        buffer = buffer.slice(cut + 2);
        cut = buffer.indexOf("\n\n");
      }
    }
  } catch {
    // Putol (offline, restart ng server, timeout): susubok ulit sa ibaba
  } finally {
    if (controller === ac) controller = null;
    setConnected(false);
    if (!ac.signal.aborted && canConnect()) {
      if (Date.now() - started > HEALTHY_MS) delay = MIN_DELAY_MS;
      scheduleRetry(nextDelay());
    }
  }
}

function handleBlock(block: string) {
  let event = "message";
  const data: string[] = [];
  for (const raw of block.split("\n")) {
    const line = raw.endsWith("\r") ? raw.slice(0, -1) : raw;
    if (line.startsWith(":")) continue; // heartbeat
    if (line.startsWith("event:")) event = line.slice(6).trim();
    else if (line.startsWith("data:")) data.push(line.slice(5).trimStart());
  }
  if (event === "ready") {
    setConnected(true);
    return;
  }
  if (event !== "hint" || data.length === 0) return;
  try {
    const hint = JSON.parse(data.join("\n")) as StreamHint;
    window.dispatchEvent(new CustomEvent<StreamHint>(HINT_EVENT, { detail: hint }));
  } catch {
    // sirang event: laktawan
  }
}

function onVisibility() {
  window.clearTimeout(hiddenTimer);
  if (document.visibilityState === "hidden") {
    hiddenTimer = window.setTimeout(close, HIDDEN_CLOSE_MS);
  } else if (!controller) {
    delay = MIN_DELAY_MS;
    void connect();
  }
}

function onConnectionChange() {
  if (connection.get().online) {
    if (!controller) {
      delay = MIN_DELAY_MS;
      void connect();
    }
  } else {
    close();
  }
}

function onStorage(e: StorageEvent) {
  // Nag-logout o nag-login sa ibang tab
  if (e.key !== "token") return;
  close();
  if (e.newValue) {
    delay = MIN_DELAY_MS;
    void connect();
  }
}

/** Sinisimulan ng bawat layout na naka-login; isinasara ilang segundo matapos umalis ang huli */
function acquire() {
  users += 1;
  window.clearTimeout(stopTimer);
  if (users === 1 && !unsubscribeConnection) {
    unsubscribeConnection = connection.subscribe(onConnectionChange);
    document.addEventListener("visibilitychange", onVisibility);
    window.addEventListener("storage", onStorage);
  }
  void connect();
}

function release() {
  users = Math.max(0, users - 1);
  if (users > 0) return;
  // Paglipat lang ng page (bagong layout agad): huwag isara
  stopTimer = window.setTimeout(() => {
    if (users > 0) return;
    close();
    unsubscribeConnection?.();
    unsubscribeConnection = null;
    document.removeEventListener("visibilitychange", onVisibility);
    window.removeEventListener("storage", onStorage);
  }, 3000);
}

/** Isara agad (hal. sa logout) */
export function stopEventStream() {
  close();
}

/** Ilagay sa layout ng naka-login na user */
export function useEventStream() {
  useEffect(() => {
    acquire();
    return release;
  }, []);
}

/** Tinatawag ang callback sa bawat pahiwatig mula sa server */
export function useStreamHint(callback: (hint: StreamHint) => void) {
  const latest = useRef(callback);
  useEffect(() => {
    latest.current = callback;
  });
  useEffect(() => {
    const handler = (e: Event) => latest.current((e as CustomEvent<StreamHint>).detail);
    window.addEventListener(HINT_EVENT, handler);
    return () => window.removeEventListener(HINT_EVENT, handler);
  }, []);
}

/** Polling: madalas kapag walang stream, madalang (pang-salo lang) kapag bukas ang stream */
export function pollInterval(connected: boolean, normalMs: number) {
  return connected ? Math.max(normalMs, 5 * 60_000) : normalMs;
}
