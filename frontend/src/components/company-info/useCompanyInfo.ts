import { useCallback, useEffect, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { getErrorMessage } from "@/lib/errors";
import { useUrlState } from "@/hooks/useTrackingUrlState";
import type { CompanyInfoPage, CompanyInfoRow, CompanyInfoSort, CompanyInfoStatus } from "@/types/companyInfo";
import { fetchCompanyInfoPage, type CompanyInfoQuery } from "@/components/company-info/api";
import { PAGE_SIZES, STATUS_OPTIONS, STORAGE_KEY } from "@/components/company-info/columns";

export interface CompanyInfoFilters {
  q: string;
  companyId: string;
  departmentId: string;
  section: string;
  status: CompanyInfoStatus;
}

const SORTS: CompanyInfoSort[] = ["name", "company", "started", "ended"];
const DEFAULT_STATUS: CompanyInfoStatus = "deployed_completed";

/** Ang filter ay nasa URL na may "ci_" sa unahan, para hindi bumangga sa sariling params ng Tracking o Students */
const P = { q: "ci_q", company: "ci_company", department: "ci_dept", section: "ci_section", status: "ci_status", sort: "ci_sort", dir: "ci_dir", page: "ci_page" };

function sizeKey() {
  try {
    return `${STORAGE_KEY}:size:${(localStorage.getItem("email") ?? "").trim().toLowerCase()}`;
  } catch {
    return `${STORAGE_KEY}:size:`;
  }
}

function readSize() {
  try {
    const n = Number(localStorage.getItem(sizeKey()));
    return (PAGE_SIZES as readonly number[]).includes(n) ? n : 10;
  } catch {
    return 10;
  }
}

/**
 * Datos ng Company information: paghahanap (may antala), filter, ayos, pahina, at ang pagbabago ng isang row nang
 * hindi kinukuha ulit ang lahat. Isang hook para sa lahat ng lugar na nagpapakita nito.
 */
export function useCompanyInfo(semesterId: number, initial?: Partial<CompanyInfoFilters>) {
  const [params] = useSearchParams();
  const pick = (k: string, fallback = "") => params.get(k) ?? fallback;
  const [q, setQ] = useState(() => initial?.q ?? pick(P.q));
  const [query, setQuery] = useState(q.trim());
  const [companyId, setCompanyId] = useState(() => initial?.companyId ?? pick(P.company));
  const [departmentId, setDepartmentId] = useState(() => initial?.departmentId ?? pick(P.department));
  const [section, setSection] = useState(() => initial?.section ?? pick(P.section));
  const [status, setStatus] = useState<CompanyInfoStatus>(() => {
    const v = initial?.status ?? pick(P.status);
    return STATUS_OPTIONS.some((o) => o.value === v) ? (v as CompanyInfoStatus) : DEFAULT_STATUS;
  });
  const [sort, setSort] = useState<CompanyInfoSort>(() => {
    const v = pick(P.sort);
    return SORTS.includes(v as CompanyInfoSort) ? (v as CompanyInfoSort) : "name";
  });
  const [dir, setDir] = useState<"asc" | "desc">(() => (pick(P.dir) === "desc" ? "desc" : "asc"));
  const [page, setPage] = useState(() => Math.max(1, Number(pick(P.page, "1")) || 1));
  const [size, setSizeState] = useState(readSize);
  const [data, setData] = useState<CompanyInfoPage | null>(null);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const [reloadKey, setReloadKey] = useState(0);

  useUrlState(
    { [P.q]: query, [P.company]: companyId, [P.department]: departmentId, [P.section]: section, [P.status]: status,
      [P.sort]: sort, [P.dir]: dir, [P.page]: page },
    { [P.status]: DEFAULT_STATUS, [P.sort]: "name", [P.dir]: "asc", [P.page]: 1 },
  );

  // Paghahanap: may kaunting antala para hindi tumawag sa bawat titik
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

  const request: CompanyInfoQuery = { semesterId, q: query, companyId, departmentId, section, status, sort, dir };
  const requestKey = JSON.stringify(request);

  useEffect(() => {
    let cancelled = false;
    fetchCompanyInfoPage(JSON.parse(requestKey) as CompanyInfoQuery, page - 1, size)
      .then((res) => {
        if (cancelled) return;
        setData(res);
        setError("");
        // Lampas na page (hal. may inalis): ang server ang nagbalik ng huling page
        if (res.page + 1 !== page) setPage(res.page + 1);
      })
      .catch((err) => {
        if (!cancelled) setError(getErrorMessage(err, "Couldn't load the company information."));
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [requestKey, page, size, reloadKey]);

  const reload = useCallback(() => setReloadKey((k) => k + 1), []);

  function sortBy(key: CompanyInfoSort) {
    if (sort === key) setDir((d) => (d === "asc" ? "desc" : "asc"));
    else {
      setSort(key);
      setDir("asc");
    }
    setPage(1);
  }

  function setFilter<K extends keyof Omit<CompanyInfoFilters, "q">>(key: K, value: CompanyInfoFilters[K]) {
    if (key === "companyId") {
      setCompanyId(value as string);
      setDepartmentId("");
    } else if (key === "departmentId") setDepartmentId(value as string);
    else if (key === "section") setSection(value as string);
    else if (key === "status") setStatus(value as CompanyInfoStatus);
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

  function patchRows(match: (r: CompanyInfoRow) => boolean, patch: Partial<CompanyInfoRow>) {
    setData((d) => (d ? { ...d, rows: d.rows.map((r) => (match(r) ? { ...r, ...patch } : r)) } : d));
  }

  const filtered = !!(query || companyId || departmentId || section || status !== DEFAULT_STATUS);

  return {
    q, setQ, companyId, departmentId, section, status, sort, dir, page, setPage, size, setSize,
    data, error, loading, reload, sortBy, setFilter, patchRows, filtered, request,
  };
}
