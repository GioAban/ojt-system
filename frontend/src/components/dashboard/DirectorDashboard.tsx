import { useCallback, useEffect, useState } from "react";
import { Building2, GraduationCap, Network, UserCog } from "lucide-react";
import api from "@/lib/api";
import { getErrorMessage } from "@/lib/errors";
import { useOnRefresh } from "@/lib/refresh";
import {
  formatCount,
  SUMMARY_CARDS,
  type DirectorSummary,
} from "@/lib/directorSummary";
import { PageHeader } from "@/components/PageHeader";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";

const ICONS = { coordinators: UserCog, students: GraduationCap, companies: Building2, departments: Network };

/** Batch 24: buod lang para sa director: apat na bilang, lahat ng semester (kasama ang naka-archive) */
export function DirectorDashboard() {
  const [summary, setSummary] = useState<DirectorSummary | null>(null);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);

  // Bawat dagdag ng "tick" = muling pagkuha (Retry o Refresh); setState sa callback lang
  const [tick, setTick] = useState(0);
  const reload = useCallback(() => {
    setLoading(true);
    setError("");
    setTick((n) => n + 1);
  }, []);

  useEffect(() => {
    let live = true;
    api
      .get<DirectorSummary>("/director/summary")
      .then((res) => live && setSummary(res.data))
      .catch((err) => live && setError(getErrorMessage(err, "Couldn't load the summary.")))
      .finally(() => live && setLoading(false));
    return () => {
      live = false;
    };
  }, [tick]);
  useOnRefresh(reload);

  return (
    <>
      <PageHeader title="Dashboard" description="A summary of the whole practicum system." />

      {error && (
        <Alert variant="destructive" className="mb-4">
          <AlertDescription className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
            {error}
            <Button variant="outline" size="sm" onClick={reload}>
              Retry
            </Button>
          </AlertDescription>
        </Alert>
      )}

      <div className="grid grid-cols-2 gap-3 sm:gap-4 lg:grid-cols-4" aria-busy={loading}>
        {SUMMARY_CARDS.map(({ key, title, rule }) => {
          const Icon = ICONS[key];
          return (
            <Card key={key} className="gap-2">
              <CardHeader className="flex flex-row items-center justify-between gap-2 space-y-0">
                <CardTitle className="text-sm font-medium text-muted-foreground">{title}</CardTitle>
                <Icon aria-hidden className="size-4 shrink-0 text-muted-foreground" />
              </CardHeader>
              <CardContent>
                {loading && !summary ? (
                  <Skeleton className="h-8 w-16" />
                ) : (
                  <p className="text-2xl font-bold tabular-nums">{summary ? formatCount(summary[key]) : "—"}</p>
                )}
                <p className="mt-1 text-xs text-muted-foreground">{rule}</p>
              </CardContent>
            </Card>
          );
        })}
      </div>

      {summary && !loading && summary.coordinators === 0 && (
        <p className="mt-4 text-sm text-muted-foreground">
          Nothing here yet. Add a semester and coordinators to get started.
        </p>
      )}
    </>
  );
}
