import { useCallback, useEffect, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { getErrorMessage } from "@/lib/errors";
import { useUrlState } from "@/hooks/useTrackingUrlState";
import { useTableView } from "@/hooks/useTableView";
import type { ListingApproval, ListingMoa, ListingPage, ListingRow, ListingSlots, ListingStatus } from "@/types/companyListing";
import { setMoaWarningDays } from "@/lib/moa";
import { fetchListingPage, type ListingQuery } from "@/components/companies/listing/api";
import {
  LISTING_DEFAULT_SORT, LISTING_GROUPS, LISTING_PAGE_SIZES, LISTING_SORT_FIELDS, LISTING_STORAGE_KEY,
} from "@/components/companies/listing/columns";

/** Ang filter ay nasa URL na may "cl_" sa unahan (gaya ng "ci_" ng Company information) */
const P = { q: "cl_q", status: "cl_status", nature: "cl_nature", approval: "cl_approval", slots: "cl_slots", dupes: "cl_dupes", moa: "cl_moa", page: "cl_page" };
const STATUSES: ListingStatus[] = ["active", "archived", "all"];
const APPROVALS: ListingApproval[] = ["all", "approved", "pending"];
const SLOTS: ListingSlots[] = ["all", "open", "full", "none"];
const MOAS: ListingMoa[] = ["all", "expiring", "expired"];

function sizeKey() {
  try {
    return `${LISTING_STORAGE_KEY}:size:${(localStorage.getItem("email") ?? "").trim().toLowerCase()}`;
  } catch {
    return `${LISTING_STORAGE_KEY}:size:`;
  }
}

function readSize() {
  try {
    const n = Number(localStorage.getItem(sizeKey()));
    return (LISTING_PAGE_SIZES as readonly number[]).includes(n) ? n : 20;
  } catch {
    return 20;
  }
}

/**
 * Batch 13: datos ng Company & department list mula sa server (pagsasala, ayos, pangkat at pahina sa server).
 * @param reloadToken kapag nagbago (hal. bagong datos ng Companies pagkatapos ng dialog), kinukuha ulit
 */
export function useCompanyListing(semesterId: number, reloadToken: unknown) {
  const [params] = useSearchParams();
  const pick = (k: string, fallback = "") => params.get(k) ?? fallback;
  const [q, setQ] = useState(() => pick(P.q));
  const [query, setQuery] = useState(q.trim());
  const [status, setStatus] = useState<ListingStatus>(() => {
    const v = pick(P.status) as ListingStatus;
    return STATUSES.includes(v) ? v : "active";
  });
  const [natureId, setNatureId] = useState(() => pick(P.nature));
  const [approval, setApproval] = useState<ListingApproval>(() => {
    const v = pick(P.approval) as ListingApproval;
    return APPROVALS.includes(v) ? v : "all";
  });
  const [slots, setSlots] = useState<ListingSlots>(() => {
    const v = pick(P.slots) as ListingSlots;
    return SLOTS.includes(v) ? v : "all";
  });
  const [duplicates, setDuplicates] = useState(() => pick(P.dupes) === "1");
  const [moa, setMoa] = useState<ListingMoa>(() => {
    const v = pick(P.moa) as ListingMoa;
    return MOAS.includes(v) ? v : "all";
  });
  const [page, setPage] = useState(() => Math.max(1, Number(pick(P.page, "1")) || 1));
  const [size, setSizeState] = useState(readSize);
  const [data, setData] = useState<ListingPage | null>(null);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const [reloadKey, setReloadKey] = useState(0);

  const view = useTableView({
    storageKey: LISTING_STORAGE_KEY, urlPrefix: "cl_", sortFields: LISTING_SORT_FIELDS,
    defaultSort: LISTING_DEFAULT_SORT, groups: LISTING_GROUPS,
  });

  useUrlState(
    { [P.q]: query, [P.status]: status, [P.nature]: natureId, [P.approval]: approval, [P.slots]: slots,
      [P.dupes]: duplicates ? "1" : "", [P.moa]: moa, [P.page]: page },
    { [P.status]: "active", [P.approval]: "all", [P.slots]: "all", [P.moa]: "all", [P.page]: 1 },
  );

  useEffect(() => {
    const id = window.setTimeout(() => {
      const next = q.trim();
      setQuery((prev) => {
        if (prev !== next) setPage(1);
        return next;
      });
    }, 300);
    return () => window.clearTimeout(id);
  }, [q]);

  const request: ListingQuery = {
    semesterId, q: query, status, natureId, approval, slots, sort: view.sortParam, group: view.group, duplicates, moa,
  };
  const requestKey = JSON.stringify(request);

  // Bagong ayos o pangkat: balik sa unang pahina
  const [lastView, setLastView] = useState(`${view.sortParam}|${view.group}`);
  if (lastView !== `${view.sortParam}|${view.group}`) {
    setLastView(`${view.sortParam}|${view.group}`);
    setPage(1);
  }

  useEffect(() => {
    let cancelled = false;
    fetchListingPage(JSON.parse(requestKey) as ListingQuery, page, size)
      .then((res) => {
        if (cancelled) return;
        setData(res);
        setError("");
        if (res.moaWarningDays !== undefined) setMoaWarningDays(res.moaWarningDays);
        if (res.page !== page) setPage(res.page);
      })
      .catch((err) => {
        if (!cancelled) setError(getErrorMessage(err, "Couldn't load the company and department list."));
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [requestKey, page, size, reloadKey, reloadToken]);

  const reload = useCallback(() => setReloadKey((k) => k + 1), []);

  function setFilter(key: "status" | "natureId" | "approval" | "slots" | "duplicates" | "moa", value: string | boolean) {
    if (key === "status") setStatus(value as ListingStatus);
    else if (key === "moa") setMoa(value as ListingMoa);
    else if (key === "natureId") setNatureId(value as string);
    else if (key === "approval") setApproval(value as ListingApproval);
    else if (key === "slots") setSlots(value as ListingSlots);
    else setDuplicates(Boolean(value));
    setPage(1);
  }

  function resetFilters() {
    setQ("");
    setQuery("");
    setStatus("active");
    setNatureId("");
    setApproval("all");
    setSlots("all");
    setDuplicates(false);
    setMoa("all");
    setPage(1);
  }

  function setSize(n: number) {
    setSizeState(n);
    setPage(1);
    try {
      localStorage.setItem(sizeKey(), String(n));
    } catch {
      // walang storage
    }
  }

  function patchRows(match: (r: ListingRow) => boolean, patch: Partial<ListingRow>) {
    setData((d) => (d ? { ...d, rows: d.rows.map((r) => (match(r) ? { ...r, ...patch } : r)) } : d));
  }

  const filtered = !!(query || natureId || status !== "active" || approval !== "all" || slots !== "all" || duplicates || moa !== "all");

  return {
    q, setQ, status, natureId, approval, slots, duplicates, moa, page, setPage, size, setSize, data, error, loading,
    reload, setFilter, resetFilters, patchRows, filtered, request, view,
  };
}
