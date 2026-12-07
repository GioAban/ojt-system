import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { Building2, ClipboardCheck, Hourglass, UserPlus } from "lucide-react";
import api from "@/lib/api";
import { useOnRefresh } from "@/lib/refresh";
import { useStreamHint } from "@/lib/eventStream";
import { KpiCard } from "@/components/charts/ChartCard";
import type { MetricId } from "@/lib/metrics/definitions";

interface Todo {
  forChecking: number;
  notSetUp: number;
  notSetUpExpiringSoon: number;
  /** Batch 19: laging 0 (wala nang pag-apply); aalisin sa susunod na release */
  pendingApplications?: number;
  /** Batch 22: tapos na ang setup, naghihintay ng verification; ang stale ay sa Email mode lang */
  waitingVerification?: number;
  waitingStale?: number;
  waitingStaleList?: { id: number; name: string; linkSentAt: string | null; linkProblem: "NOT_SENT" | "NOT_ME" | null }[];
}

/** "To do" ng coordinator: bawat bilang ay isang pindot papunta sa mismong listahan */
export function TodoCard({ semesterId }: { semesterId: number }) {
  const [todo, setTodo] = useState<Todo | null>(null);
  const [requests, setRequests] = useState<number | null>(null);
  const [tick, setTick] = useState(0);
  useOnRefresh(() => setTick((t) => t + 1));
  useStreamHint(() => setTick((t) => t + 1));

  useEffect(() => {
    let cancelled = false;
    api
      .get<Todo>("/coordinator/dashboard/todo", { params: { semesterId } })
      .then((res) => { if (!cancelled) setTodo(res.data); })
      .catch(() => undefined);
    api
      .get<{ count: number }>("/coordinator/company-requests/pending-count", { params: { semesterId } })
      .then((res) => { if (!cancelled) setRequests(res.data.count); })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, [semesterId, tick]);

  const items: { metric: MetricId; count: number | undefined; to: string; Icon: typeof ClipboardCheck; detail?: string }[] = [
    { metric: "todoForChecking", count: todo?.forChecking, to: "/coordinator/tracking?need=checking", Icon: ClipboardCheck },
    { metric: "todoNotSetUp", count: todo?.notSetUp, to: "/coordinator/students?account=notsetup", Icon: UserPlus,
      detail: todo && todo.notSetUpExpiringSoon > 0 ? `${todo.notSetUpExpiringSoon} expire within 7 days` : undefined },
    { metric: "todoWaitingVerification", count: todo?.waitingVerification, to: "/coordinator/students?account=waiting", Icon: Hourglass },
    { metric: "todoCompanyRequests", count: requests ?? undefined, to: "/coordinator/host-training-establishments?tab=requests", Icon: Building2 },
  ];

  return (
    <section aria-labelledby="todo-title" className="mb-4 rounded-xl border bg-card p-4">
      <h2 id="todo-title" className="mb-3 text-sm font-semibold">To do</h2>
      <div className="grid grid-cols-1 gap-2 sm:grid-cols-2 xl:grid-cols-4">
        {items.map((i) => (
          <KpiCard key={i.metric} metric={i.metric} icon={i.Icon} href={i.to} value={i.count === undefined ? "–" : String(i.count)}
            detail={i.detail}
            attention={(i.count ?? 0) > 0} className="p-3" />
        ))}
      </div>
      {todo && (todo.waitingStale ?? 0) > 0 && (
        <div className="mt-3 rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-sm">
          <p className="font-medium">Link sent over a day ago or not delivered:</p>
          <p className="text-muted-foreground">
            {(todo.waitingStaleList ?? []).map((s, i) => (
              <span key={s.id}>
                {i > 0 && " · "}
                <Link className="underline underline-offset-2 hover:text-foreground" to={`/coordinator/students?account=waiting&student=${s.id}`}>
                  {s.name}
                </Link>
              </span>
            ))}
            {(todo.waitingStale ?? 0) > (todo.waitingStaleList ?? []).length
              && ` and ${(todo.waitingStale ?? 0) - (todo.waitingStaleList ?? []).length} more`}
          </p>
          <p className="text-muted-foreground">You can verify them yourself.</p>
        </div>
      )}
    </section>
  );
}
