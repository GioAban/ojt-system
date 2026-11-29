import axios from "axios";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { notify } from "@/lib/notify";
import { connection, isOffline } from "@/offline/connection";
import { FEATURE_DBS, createDraftStore, plainKey, type DraftRecord } from "@/offline/draftStore";
import { refreshSyncSummary } from "@/offline/syncSummary";

/**
 * Mga file na hindi pa na-upload (offline o putol ang koneksyon). Naka-imbak sa IndexedDB ng device at
 * ina-upload kapag may koneksyon na. Binubura lang kapag sinabi ng server na natanggap na.
 */

export interface QueuedFile {
  scope: string;
  refId: string;
  name: string;
  type: string;
  size: number;
  blob: Blob;
}

/** Pinakamalaking file na itatabi sa device */
export const QUEUE_MAX_FILE = 10 * 1024 * 1024;
/** Kabuuang laki ng nakapila bawat user */
export const QUEUE_MAX_TOTAL = 50 * 1024 * 1024;

const store = createDraftStore<QueuedFile>(FEATURE_DBS.upload);
const CHANGED = "practicum-upload-queue-changed";

function changed() {
  window.dispatchEvent(new Event(CHANGED));
  void refreshSyncSummary();
}

export function onQueueChanged(listener: () => void) {
  window.addEventListener(CHANGED, listener);
  return () => window.removeEventListener(CHANGED, listener);
}

export async function queuedFor(scope: string, refId: string): Promise<DraftRecord<QueuedFile>[]> {
  return (await store.mine())
    .filter((r) => r.data.scope === scope && r.data.refId === refId)
    .sort((a, b) => a.clientUpdatedAt - b.clientUpdatedAt);
}

/** Hindi network ang problema kundi ang server (hal. 400, 409): hindi ito iuulit nang kusa */
export function isServerRejection(err: unknown) {
  return axios.isAxiosError(err) && err.response !== undefined;
}

/**
 * Itinatabi ang file para i-upload mamaya.
 * @returns null kung naitabi, o ang dahilan kung bakit hindi
 */
export async function enqueue(scope: string, refId: string, title: string, file: File): Promise<string | null> {
  if (file.size > QUEUE_MAX_FILE) return `${file.name} is too big to keep offline (limit 10 MB). Upload it when you're online.`;
  const total = (await store.mine()).reduce((sum, r) => sum + r.data.size, 0);
  if (total + file.size > QUEUE_MAX_TOTAL) return "There's no more room for offline uploads on this device (50 MB). Go online to send the waiting files first.";
  const now = Date.now();
  const ok = await store.save({
    key: `${scope}:${refId}:${now}:${file.name}`,
    label: "Waiting to upload",
    detail: `${file.name} · ${title}`,
    link: `/student/work/${scope}/${refId}`,
    dirty: true,
    clientUpdatedAt: now,
    data: { scope, refId, name: file.name, type: file.type, size: file.size, blob: file },
  });
  if (!ok) return "Couldn't keep the file on this device. Please try again when you're online.";
  changed();
  return null;
}

export async function removeQueued(record: DraftRecord<QueuedFile>) {
  await store.remove(plainKey(record));
  changed();
}

let running: Promise<void> | null = null;

/** Ina-upload ang lahat ng nakapila (isa-isa). Ang tinanggihan ng server ay naiiwan na may dahilan. */
export function processQueue(): Promise<void> {
  if (running) return running;
  running = (async () => {
    if (isOffline() || !localStorage.getItem("token")) return;
    const items = (await store.mine()).filter((r) => !r.error).sort((a, b) => a.clientUpdatedAt - b.clientUpdatedAt);
    let sent = 0;
    for (const r of items) {
      if (isOffline()) break;
      const form = new FormData();
      form.append("file", new File([r.data.blob], r.data.name, { type: r.data.type || "application/octet-stream" }));
      try {
        await api.post(`/student/work/${r.data.scope}/${r.data.refId}/files`, form);
        await store.remove(plainKey(r));
        sent += 1;
      } catch (err) {
        if (!isServerRejection(err)) break; // putol ulit: subukan sa susunod
        // Tinanggihan (hal. Checked na, sobrang laki): itabi ang dahilan, huwag burahin
        await store.save({ ...r, key: plainKey(r), error: getErrorMessage(err, "The server didn't accept this file.") });
      }
    }
    if (sent > 0) notify.success(`${sent} waiting file${sent === 1 ? " was" : "s were"} uploaded.`);
    if (items.length > 0) changed();
  })().finally(() => {
    running = null;
  });
  return running;
}

/** Subukan ulit ang isang tinanggihan (inaalis ang dahilan) */
export async function retryQueued(record: DraftRecord<QueuedFile>) {
  await store.save({ ...record, key: plainKey(record), error: undefined });
  changed();
  await processQueue();
}

let started = false;

/** Sinisimulan isang beses: tuwing babalik ang koneksyon at sa pagbukas ng app */
export function startUploadQueue() {
  if (started || typeof window === "undefined") return;
  started = true;
  let wasOnline = connection.get().online;
  connection.subscribe(() => {
    const online = connection.get().online;
    if (online && !wasOnline) void processQueue();
    wasOnline = online;
  });
  void processQueue();
}
