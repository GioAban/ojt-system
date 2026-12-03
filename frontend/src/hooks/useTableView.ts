import { useCallback, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { useUrlState } from "@/hooks/useTrackingUrlState";

/**
 * Batch 13: ayos (hanggang dalawa), pangkat at mga nakatiklop na pangkat ng isang table.
 * Naaalala kada coordinator (localStorage na may email ng may-ari, gaya ng useHiddenColumns) at nasa URL din
 * (`${prefix}sort`, `${prefix}group`) para gumana ang link at ang reload.
 */

export interface SortKey {
  field: string;
  desc: boolean;
}

const PREFIX = "ojt-table-view:";

function owned(key: string) {
  try {
    const owner = (window.localStorage.getItem("email") ?? "").trim().toLowerCase();
    return `${PREFIX}${owner ? `${owner}:` : ""}${key}`;
  } catch {
    return PREFIX + key;
  }
}

interface Stored {
  sort?: string;
  group?: string;
  collapsed?: string[];
}

function readStored(key: string): Stored {
  try {
    const raw = window.localStorage.getItem(owned(key));
    const v: unknown = raw ? JSON.parse(raw) : null;
    return v && typeof v === "object" ? (v as Stored) : {};
  } catch {
    return {};
  }
}

function writeStored(key: string, value: Stored) {
  try {
    window.localStorage.setItem(owned(key), JSON.stringify(value));
  } catch {
    // walang storage: gumagana pa rin hanggang i-refresh
  }
}

/** "company:asc,department:desc" ⇄ SortKey[]; ang hindi kilalang field ay tinatanggal */
export function parseSort(raw: string | null | undefined, allowed: readonly string[]): SortKey[] {
  if (!raw) return [];
  const out: SortKey[] = [];
  for (const part of raw.split(",")) {
    const [field, dir] = part.split(":");
    if (!field || !allowed.includes(field) || out.some((k) => k.field === field)) continue;
    out.push({ field, desc: dir === "desc" });
  }
  return out.slice(0, 2);
}

export function formatSort(keys: SortKey[]) {
  return keys.map((k) => `${k.field}:${k.desc ? "desc" : "asc"}`).join(",");
}

/** Para sa aria-sort ng header */
export function ariaSort(keys: SortKey[], field: string): "ascending" | "descending" | undefined {
  const k = keys.find((x) => x.field === field);
  return k ? (k.desc ? "descending" : "ascending") : undefined;
}

export function useTableView(options: {
  storageKey: string;
  urlPrefix: string;
  sortFields: readonly string[];
  defaultSort: SortKey[];
  groups: readonly string[];
  defaultGroup?: string;
}) {
  const { storageKey, urlPrefix, sortFields, defaultSort, groups, defaultGroup = "none" } = options;
  const [params] = useSearchParams();
  const [state, setState] = useState(() => {
    const stored = readStored(storageKey);
    const urlSort = parseSort(params.get(`${urlPrefix}sort`), sortFields);
    const storedSort = parseSort(stored.sort, sortFields);
    const urlGroup = params.get(`${urlPrefix}group`);
    const group = urlGroup && groups.includes(urlGroup) ? urlGroup
      : stored.group && groups.includes(stored.group) ? stored.group : defaultGroup;
    return {
      sort: urlSort.length ? urlSort : storedSort.length ? storedSort : defaultSort,
      group,
      collapsed: new Set(stored.collapsed ?? []),
    };
  });

  const defaultSortText = formatSort(defaultSort);
  useUrlState(
    { [`${urlPrefix}sort`]: formatSort(state.sort), [`${urlPrefix}group`]: state.group },
    { [`${urlPrefix}sort`]: defaultSortText, [`${urlPrefix}group`]: defaultGroup },
  );

  const commit = useCallback((next: { sort: SortKey[]; group: string; collapsed: Set<string> }) => {
    setState(next);
    writeStored(storageKey, { sort: formatSort(next.sort), group: next.group, collapsed: [...next.collapsed].slice(-200) });
  }, [storageKey]);

  /** Pindot sa header: pataas → pababa → balik sa default. Shift (additive): idinadagdag bilang "Then by". */
  function toggleSort(field: string, additive = false) {
    const current = state.sort.find((k) => k.field === field);
    let next: SortKey[];
    if (additive && state.sort.length > 0 && state.sort[0].field !== field) {
      next = [state.sort[0], { field, desc: current ? !current.desc : false }];
    } else if (!current || state.sort[0].field !== field) {
      next = [{ field, desc: false }];
    } else if (!current.desc) {
      next = [{ field, desc: true }];
    } else {
      next = defaultSort;
    }
    commit({ ...state, sort: next });
  }

  return {
    sort: state.sort,
    sortParam: formatSort(state.sort),
    setSort: (sort: SortKey[]) => commit({ ...state, sort: sort.length ? sort.slice(0, 2) : defaultSort }),
    toggleSort,
    group: state.group,
    setGroup: (group: string) => commit({ ...state, group: groups.includes(group) ? group : defaultGroup }),
    isCollapsed: (key: string) => state.collapsed.has(key),
    toggleCollapsed: (key: string) => {
      const next = new Set(state.collapsed);
      if (next.has(key)) next.delete(key);
      else next.add(key);
      commit({ ...state, collapsed: next });
    },
    reset: () => commit({ sort: defaultSort, group: defaultGroup, collapsed: new Set() }),
  };
}

export type TableView = ReturnType<typeof useTableView>;
