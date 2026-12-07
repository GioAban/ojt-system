import { useCallback, useEffect, useId, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { Building2, Lightbulb, RefreshCw, Search, WifiOff, X } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { useRefreshKey } from "@/lib/refresh";
import { CACHED_AT_HEADER } from "@/offline/readCache";
import { useConnection } from "@/offline/connection";
import { DashboardLayout } from "@/components/DashboardLayout";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { NativeSelect, NativeSelectOption } from "@/components/ui/native-select";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { CompanyCard } from "@/components/directory/CompanyCard";
import { CompanyDetail } from "@/components/directory/CompanyDetail";
import {
  DIRECTORY_PATH,
  MATCH_NOTE,
  NO_FILTERS,
  PROFILE_SKILLS,
  SKILLS_HINT,
  applyFilters,
  defaultSort,
  emptyText,
  hasFilters,
  industries,
  lastUpdated,
  sortsFor,
  summary,
  type DirectoryCompany,
  type DirectoryList,
  type Filters,
  type SortKey,
} from "@/lib/directory";

/**
 * Batch 19: Companies directory ng student, basa lang. Walang Apply: ang coordinator ang naglalagay ng student.
 * Ang sagot ng server ay walang supervisor, contact, MOA o pangalan ng ibang student (StudentDirectoryDtos).
 * Offline: ang huling naka-save na listahan (readCache), may "Last updated ...".
 * Amendment 2: rekomendasyon ayon sa skills (galing sa server, para sa student na ito lang). Ang naka-save na kopya
 * ay may tugma noong huling load; pagbalik online, bagong tugma na (kasama ang bagong skills mula sa Profile).
 */
function CardSkeleton() {
  return (
    <div className="flex flex-col gap-4 rounded-2xl border bg-card p-4" aria-hidden="true">
      <div className="flex items-start gap-3">
        <Skeleton className="h-11 w-11 rounded-xl" />
        <div className="flex flex-1 flex-col gap-2">
          <Skeleton className="h-4 w-3/4" />
          <Skeleton className="h-3 w-1/2" />
        </div>
      </div>
      <Skeleton className="h-4 w-1/2" />
      <Skeleton className="h-1 w-full" />
      <div className="flex gap-1.5">
        <Skeleton className="h-5 w-14 rounded-full" />
        <Skeleton className="h-5 w-16 rounded-full" />
      </div>
    </div>
  );
}

function Empty({ title, children }: { title: string; children?: React.ReactNode }) {
  return (
    <div className="flex flex-col items-center gap-3 rounded-2xl border border-dashed bg-card px-6 py-14 text-center">
      <span className="flex h-12 w-12 items-center justify-center rounded-full bg-primary/10 text-primary">
        <Building2 className="h-6 w-6" aria-hidden="true" />
      </span>
      <p className="max-w-sm text-sm text-muted-foreground">{title}</p>
      {children}
    </div>
  );
}

export default function StudentCompanyDirectory() {
  const [data, setData] = useState<DirectoryList | null>(null);
  const [cachedAt, setCachedAt] = useState<number | null>(null);
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const [filters, setFilters] = useState<Filters>(NO_FILTERS);
  /** null = ang default (Best match kapag may skills) */
  const [sortPick, setSortPick] = useState<SortKey | null>(null);
  const [selected, setSelected] = useState<DirectoryCompany | null>(null);
  const refreshKey = useRefreshKey();
  const { online } = useConnection();
  const ids = { search: useId(), open: useId(), recommended: useId(), industry: useId(), sort: useId() };

  useEffect(() => {
    let cancelled = false;
    api
      .get<DirectoryList>(DIRECTORY_PATH)
      .then((res) => {
        if (cancelled) return;
        const cached = Number(res.headers?.[CACHED_AT_HEADER]);
        setData(res.data);
        setCachedAt(Number.isFinite(cached) && cached > 0 ? cached : null);
        setError("");
      })
      .catch((err) => !cancelled && setError(getErrorMessage(err, "Couldn't load the companies.")));
    return () => {
      cancelled = true;
    };
  }, [attempt, refreshKey]);

  const retry = useCallback(() => {
    setError("");
    setAttempt((n) => n + 1);
  }, []);

  const all = useMemo(() => data?.companies ?? [], [data]);
  const hasSkills = data?.hasSkills === true;
  const sortOptions = sortsFor(hasSkills);
  const sort = sortPick && sortOptions.some((o) => o.value === sortPick) ? sortPick : defaultSort(hasSkills);
  const active = useMemo(
    () => ({ ...filters, sort, recommendedOnly: hasSkills && filters.recommendedOnly }),
    [filters, sort, hasSkills],
  );
  const shown = useMemo(() => applyFilters(all, active), [all, active]);
  const industryOptions = useMemo(() => industries(all), [all]);
  const set = <K extends keyof Filters>(key: K, value: Filters[K]) => setFilters((f) => ({ ...f, [key]: value }));
  const offlineCopy = cachedAt !== null || (!online && data !== null);
  const clear = () => setFilters(NO_FILTERS);

  return (
    <DashboardLayout>
      <div className="mx-auto flex w-full max-w-6xl min-w-0 flex-col gap-5">
        <header className="min-w-0">
          <h1 className="text-2xl font-semibold tracking-tight">Companies</h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Companies your coordinator works with{data?.semester ? ` in ${data.semester}` : " this semester"}. You can't
            apply here: your coordinator places students.
          </p>
        </header>

        {offlineCopy && (
          <p className="flex items-center gap-2 rounded-xl border bg-muted/50 px-3 py-2 text-sm text-muted-foreground" role="status">
            <WifiOff className="h-4 w-4 shrink-0" aria-hidden="true" />
            <span>{cachedAt ? `Saved list. ${lastUpdated(cachedAt)}.` : "Saved list."}</span>
          </p>
        )}

        {data && !hasSkills && all.length > 0 && (
          <p className="flex items-start gap-2 rounded-xl border bg-card px-3 py-2 text-sm">
            <Lightbulb className="mt-0.5 h-4 w-4 shrink-0 text-muted-foreground" aria-hidden="true" />
            <span>
              {SKILLS_HINT}{" "}
              <Link to={PROFILE_SKILLS} className="font-medium text-primary underline-offset-4 hover:underline">
                Add skills
              </Link>
            </span>
          </p>
        )}

        {/* Mga filter: patong sa phone, isang hanay sa desktop */}
        <div className="flex min-w-0 flex-col gap-3 lg:flex-row lg:items-end">
          <div className="flex min-w-0 flex-1 flex-col gap-1.5">
            <Label htmlFor={ids.search}>Search</Label>
            <div className="relative min-w-0">
              <Search className="pointer-events-none absolute top-1/2 left-2.5 h-4 w-4 -translate-y-1/2 text-muted-foreground" aria-hidden="true" />
              <Input
                id={ids.search}
                type="search"
                placeholder="Company or department name"
                className="pl-8"
                value={filters.search}
                onChange={(e) => set("search", e.target.value)}
              />
            </div>
          </div>
          <div className="flex min-w-0 flex-col gap-3 sm:flex-row sm:items-end">
            <div className="flex flex-wrap gap-x-5 gap-y-1">
              <div className="flex h-8 items-center gap-2 pointer-coarse:h-11">
                <Switch id={ids.open} checked={filters.openOnly} onCheckedChange={(v) => set("openOnly", v)} />
                <Label htmlFor={ids.open} className="cursor-pointer">Open slots only</Label>
              </div>
              {hasSkills && (
                <div className="flex h-8 items-center gap-2 pointer-coarse:h-11">
                  <Switch
                    id={ids.recommended}
                    checked={filters.recommendedOnly}
                    onCheckedChange={(v) => set("recommendedOnly", v)}
                  />
                  <Label htmlFor={ids.recommended} className="cursor-pointer">Recommended only</Label>
                </div>
              )}
            </div>
            {/* Sa phone: magkatabi ang Industry at Sort, buong lapad */}
            <div className="grid min-w-0 grid-cols-2 gap-3 sm:flex">
              <div className="flex min-w-0 flex-col gap-1.5">
                <Label htmlFor={ids.industry}>Industry</Label>
                <NativeSelect
                  id={ids.industry}
                  className="sm:w-48"
                  value={filters.industry}
                  onChange={(e) => set("industry", e.target.value)}
                >
                  <NativeSelectOption value="">All industries</NativeSelectOption>
                  {industryOptions.map((i) => (
                    <NativeSelectOption key={i} value={i}>{i}</NativeSelectOption>
                  ))}
                </NativeSelect>
              </div>
              <div className="flex min-w-0 flex-col gap-1.5">
                <Label htmlFor={ids.sort}>Sort</Label>
                <NativeSelect
                  id={ids.sort}
                  className="sm:w-44"
                  value={sort}
                  onChange={(e) => setSortPick(e.target.value as SortKey)}
                >
                  {sortOptions.map((s) => (
                    <NativeSelectOption key={s.value} value={s.value}>{s.label}</NativeSelectOption>
                  ))}
                </NativeSelect>
              </div>
            </div>
          </div>
        </div>

        {data && all.length > 0 && (
          <p className="text-sm text-muted-foreground" aria-live="polite">{summary(shown)}</p>
        )}

        {error && !data && (
          !online ? (
            <Empty title="You're offline. Companies show here after you open this page once online." />
          ) : (
            <div className="flex flex-col items-center gap-3 rounded-2xl border border-dashed px-6 py-14 text-center" role="alert">
              <p className="text-sm text-destructive">{error}</p>
              <Button type="button" variant="outline" size="sm" onClick={retry}>
                <RefreshCw className="h-4 w-4" aria-hidden="true" /> Retry
              </Button>
            </div>
          )
        )}

        {!data && !error && (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3" aria-busy="true" aria-label="Loading companies">
            {Array.from({ length: 6 }, (_, i) => <CardSkeleton key={i} />)}
          </div>
        )}

        {data && all.length === 0 && <Empty title="No companies yet. Your coordinator will add them." />}

        {data && all.length > 0 && shown.length === 0 && (
          <Empty title={emptyText(active)}>
            <Button type="button" variant="outline" size="sm" onClick={clear}>
              <X className="h-4 w-4" aria-hidden="true" /> Clear filters
            </Button>
          </Empty>
        )}

        {shown.length > 0 && (
          <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3" aria-label="Companies">
            {shown.map((c) => (
              <li key={c.id} className="min-w-0">
                <CompanyCard company={c} onOpen={setSelected} />
              </li>
            ))}
          </ul>
        )}

        {hasFilters(active) && shown.length > 0 && (
          <div>
            <Button type="button" variant="ghost" size="sm" onClick={clear}>
              <X className="h-4 w-4" aria-hidden="true" /> Clear filters
            </Button>
          </div>
        )}

        {hasSkills && all.length > 0 && <p className="text-xs text-muted-foreground">{MATCH_NOTE}</p>}
      </div>

      <CompanyDetail company={selected} onClose={() => setSelected(null)} />
    </DashboardLayout>
  );
}
