import { useCallback, useEffect, useRef, useState } from "react";
import type { DraftStore } from "@/offline/draftStore";
import { refreshSyncSummary } from "@/offline/syncSummary";

interface Meta {
  label: string;
  detail?: string;
  link: string;
}

/**
 * Itinatabi sa device ang tinatype sa isang form hanggang maipadala (hal. Complete profile, Request company,
 * comment). Hindi ito kusang nagpapadala sa server: ang user pa rin ang pipindot ng Submit/Send.
 *
 * @param key null = huwag itabi (hal. sarado ang dialog)
 * @param restore tinatawag kapag may naiwang draft pagbukas
 */
export function useFormDraft<T>(store: DraftStore<T>, key: string | null, meta: Meta, value: T, restore: (value: T) => void) {
  const [restored, setRestored] = useState(false);
  const loadedKey = useRef<string | null>(null);
  const baseline = useRef<string | null>(null);
  const restoreRef = useRef(restore);
  const metaRef = useRef(meta);
  const serialized = JSON.stringify(value);
  const latest = useRef(serialized);
  useEffect(() => {
    restoreRef.current = restore;
    metaRef.current = meta;
    latest.current = serialized;
  });

  // Pagbukas: ibalik ang naiwang draft
  useEffect(() => {
    if (!key) return;
    let cancelled = false;
    loadedKey.current = null;
    baseline.current = null;
    void store.load(key).then((draft) => {
      if (cancelled) return;
      loadedKey.current = key;
      if (draft?.dirty) {
        // Ang naibalik ang simula (naka-save na ito)
        baseline.current = JSON.stringify(draft.data);
        restoreRef.current(draft.data);
        setRestored(true);
      } else {
        baseline.current = latest.current;
      }
    });
    return () => {
      cancelled = true;
    };
  }, [store, key]);

  // Bawat pagbabago (may kaunting antala): itabi
  useEffect(() => {
    if (!key || loadedKey.current !== key || baseline.current === null) return;
    if (serialized === baseline.current) return;
    const id = window.setTimeout(() => {
      void store
        .save({ key, ...metaRef.current, dirty: true, clientUpdatedAt: Date.now(), data: JSON.parse(serialized) as T })
        .then(() => refreshSyncSummary());
    }, 400);
    return () => window.clearTimeout(id);
  }, [store, key, serialized]);

  /**
   * Naipadala na: burahin ang kopya sa device.
   * @param next ang bagong laman ng form pagkatapos maipadala (hal. "" sa comment), para hindi ito itabi
   *   bilang bagong hindi naipadalang draft. Wala = ang kasalukuyang laman.
   */
  const clear = useCallback(async (next?: T) => {
    if (!key) return;
    baseline.current = next === undefined ? latest.current : JSON.stringify(next);
    await store.remove(key);
    setRestored(false);
    void refreshSyncSummary();
  }, [store, key]);

  return { restored, clear };
}
