import { useEffect, useState } from "react";
import api from "@/lib/api";
import {
  defaultCategory,
  hasPeriodFileChanges,
  periodFilesBase,
  periodFilesProblem,
  savePeriodFiles,
  type PendingPeriodFile,
  type PeriodFilesList,
  type PeriodMaterial,
  type PeriodType,
} from "@/lib/periodFiles";

/**
 * Batch 31: ang estado ng mga file ng isang weekly report period o DTR month (opsyonal). Ginagamit ng
 * RequirementFormDialog, AddWeekDialog at AddMonthDialog. Walang nase-save hangga't hindi pinipindot ang Save.
 */
export function usePeriodFiles(type: PeriodType, periodId: number | null) {
  const [existing, setExisting] = useState<PeriodMaterial[]>([]);
  const [template, setTemplate] = useState<PeriodFilesList["template"]>(null);
  const [removedIds, setRemovedIds] = useState<number[]>([]);
  const [edits, setEdits] = useState<Record<number, { title: string; category: string }>>({});
  const [pending, setPending] = useState<PendingPeriodFile[]>([]);
  const [progress, setProgress] = useState<number | null>(null);
  const [loaded, setLoaded] = useState(periodId === null);

  useEffect(() => {
    if (periodId === null) return;
    let cancelled = false;
    api
      .get<PeriodFilesList>(periodFilesBase(type, periodId))
      .then((res) => {
        if (cancelled) return;
        setExisting(res.data.items ?? []);
        setTemplate(res.data.template ?? null);
      })
      .catch(() => {
        // hindi lumabas ang mga file; pwede pa ring mag-edit
      })
      .finally(() => {
        if (!cancelled) setLoaded(true);
      });
    return () => {
      cancelled = true;
    };
  }, [type, periodId]);

  const changes = { removedIds, edits, pending };
  const visible = existing.filter((m) => !removedIds.includes(m.id));

  /** Para sa AttachmentPicker: pinapanatili ang title at uri ng mga napili na */
  function setFiles(files: File[]) {
    setPending((prev) => {
      const kept = prev.filter((p) => files.includes(p.file));
      const added = files
        .filter((f) => !prev.some((p) => p.file === f))
        .map((f, i) => ({
          key: `${Date.now()}-${i}-${f.name}`,
          file: f,
          title: "",
          category: defaultCategory(type),
        }));
      return [...kept, ...added];
    });
  }

  function updatePending(file: File, patch: Partial<Pick<PendingPeriodFile, "title" | "category">>) {
    setPending((prev) => prev.map((p) => (p.file === file ? { ...p, ...patch } : p)));
  }

  function editExisting(m: PeriodMaterial, patch: { title?: string; category?: string }) {
    setEdits((prev) => {
      const current = prev[m.id] ?? { title: m.title ?? "", category: m.category ?? defaultCategory(type) };
      const next = { ...current, ...patch };
      const copy = { ...prev };
      if (next.title === (m.title ?? "") && next.category === (m.category ?? defaultCategory(type))) delete copy[m.id];
      else copy[m.id] = next;
      return copy;
    });
  }

  /** null = walang problema */
  function problem() {
    return periodFilesProblem(changes, existing);
  }

  /** Sine-save sa period na ito. @return true kung may file na lilinisin pa mamaya */
  async function save(id: number) {
    if (!hasPeriodFileChanges(changes)) return false;
    return savePeriodFiles(type, id, changes, {
      onRemoved: (mid) => {
        setExisting((prev) => prev.filter((m) => m.id !== mid));
        setRemovedIds((prev) => prev.filter((x) => x !== mid));
      },
      onEdited: (mid) =>
        setEdits((prev) => {
          const copy = { ...prev };
          delete copy[mid];
          return copy;
        }),
      onUploaded: () => setPending([]),
      onProgress: setProgress,
    });
  }

  return {
    type,
    periodId,
    loaded,
    existing,
    visible,
    template,
    pending,
    edits,
    progress,
    changed: hasPeriodFileChanges(changes),
    setFiles,
    updatePending,
    editExisting,
    remove: (id: number) => setRemovedIds((prev) => [...prev, id]),
    problem,
    save,
  };
}

export type PeriodFilesState = ReturnType<typeof usePeriodFiles>;
