// Maliit na pangkalahatang draft store sa IndexedDB (walang library). Bawat feature ay may SARILING database,
// para hindi magalaw ang upgrade ng iba (tingnan ang offline/drafts.ts, na nagbabasa lang).

import { currentOwner } from "@/offline/session";

/** Isang naka-save na draft. Ang "dirty" ay hindi pa naipapadala sa server. */
export interface DraftRecord<T> {
  key: string;
  /** Email ng may-ari (para sa logout at Sync center) */
  ownerEmail: string;
  /** Para sa Sync center */
  label: string;
  detail?: string;
  link: string;
  dirty: boolean;
  clientUpdatedAt: number;
  data: T;
  /** Huling dahilan kung bakit hindi naipadala (hal. galing sa server) */
  error?: string;
}

/** Ang mga database ng mga bagong draft (binabasa ng offline/drafts.ts) */
export const FEATURE_DBS = {
  evaluation: "practicum-evaluation-drafts",
  profile: "practicum-profile-draft",
  companyRequest: "practicum-company-request-draft",
  comment: "practicum-comment-drafts",
  upload: "practicum-upload-queue",
} as const;

export const DRAFT_STORE = "drafts";

export interface DraftStore<T> {
  load: (key: string) => Promise<DraftRecord<T> | null>;
  save: (record: Omit<DraftRecord<T>, "ownerEmail"> & { ownerEmail?: string }) => Promise<boolean>;
  remove: (key: string) => Promise<void>;
  /** Lahat ng sa kasalukuyang user */
  mine: () => Promise<DraftRecord<T>[]>;
}

const opened = new Map<string, Promise<IDBDatabase>>();

function open(dbName: string): Promise<IDBDatabase> {
  let p = opened.get(dbName);
  if (!p) {
    p = new Promise<IDBDatabase>((resolve, reject) => {
      if (typeof indexedDB === "undefined") return reject(new Error("IndexedDB unavailable"));
      const req = indexedDB.open(dbName, 1);
      req.onupgradeneeded = () => {
        if (!req.result.objectStoreNames.contains(DRAFT_STORE)) req.result.createObjectStore(DRAFT_STORE, { keyPath: "key" });
      };
      req.onsuccess = () => {
        // Kapag binura ng logout (deleteDatabase), isara para hindi ito maharangan
        req.result.onversionchange = () => {
          req.result.close();
          opened.delete(dbName);
        };
        resolve(req.result);
      };
      req.onerror = () => reject(req.error);
    }).catch((err) => {
      opened.delete(dbName);
      throw err;
    });
    opened.set(dbName, p);
  }
  return p;
}

function owner() {
  return (currentOwner() ?? localStorage.getItem("email") ?? "").toLowerCase();
}

/** Isang store para sa isang feature. Ang key ay laging may email ng may-ari para hindi maghalo sa iisang device. */
export function createDraftStore<T>(dbName: string): DraftStore<T> {
  const scoped = (key: string) => `${owner()}|${key}`;
  return {
    async load(key) {
      try {
        const db = await open(dbName);
        return await new Promise((resolve) => {
          const req = db.transaction(DRAFT_STORE, "readonly").objectStore(DRAFT_STORE).get(scoped(key));
          req.onsuccess = () => resolve((req.result as DraftRecord<T> | undefined) ?? null);
          req.onerror = () => resolve(null);
        });
      } catch {
        return null;
      }
    },
    async save(record) {
      try {
        const db = await open(dbName);
        const full: DraftRecord<T> = { ...record, key: scoped(record.key), ownerEmail: record.ownerEmail ?? owner() };
        return await new Promise((resolve) => {
          const tx = db.transaction(DRAFT_STORE, "readwrite");
          tx.objectStore(DRAFT_STORE).put(full);
          tx.oncomplete = () => resolve(true);
          tx.onerror = () => resolve(false);
          tx.onabort = () => resolve(false);
        });
      } catch {
        return false;
      }
    },
    async remove(key) {
      try {
        const db = await open(dbName);
        await new Promise<void>((resolve) => {
          const tx = db.transaction(DRAFT_STORE, "readwrite");
          tx.objectStore(DRAFT_STORE).delete(scoped(key));
          tx.oncomplete = () => resolve();
          tx.onerror = () => resolve();
          tx.onabort = () => resolve();
        });
      } catch {
        // wala nang gagawin
      }
    },
    async mine() {
      try {
        const db = await open(dbName);
        const me = owner();
        return await new Promise((resolve) => {
          const req = db.transaction(DRAFT_STORE, "readonly").objectStore(DRAFT_STORE).getAll();
          req.onsuccess = () =>
            resolve(((req.result as DraftRecord<T>[]) ?? []).filter((r) => r.ownerEmail.toLowerCase() === me));
          req.onerror = () => resolve([]);
        });
      } catch {
        return [];
      }
    },
  };
}

/** Ang key na nakikita ng tumatawag (walang email) */
export function plainKey(record: { key: string }) {
  const i = record.key.indexOf("|");
  return i < 0 ? record.key : record.key.slice(i + 1);
}
