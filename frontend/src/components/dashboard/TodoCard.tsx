import { useEffect, useState } from "react";
import { Building2, ClipboardCheck, Send, UserPlus } from "lucide-react";
import api from "@/lib/api";
import { useOnRefresh } from "@/lib/refresh";
import { useStreamHint } from "@/lib/eventStream";
import { KpiCard } from "@/components/charts/ChartCard";
import type { MetricId } from "@/lib/metrics/definitions";

interface Todo {
  forChecking: number;
  pendingRegistrations: number;
  pendingApplications: number;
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

  const items: { metric: MetricId; count: number | undefined; to: string; Icon: typeof ClipboardCheck }[] = [
    { metric: "todoForChecking", count: todo?.forChecking, to: "/coordinator/tracking?need=checking", Icon: ClipboardCheck },
    { metric: "todoRegistrations", count: todo?.pendingRegistrations, to: "/coordinator/students?tab=registrations", Icon: UserPlus },
    { metric: "todoCompanyRequests", count: requests ?? undefined, to: "/coordinator/host-training-establishments?tab=requests", Icon: Building2 },
    { metric: "todoApplications", count: todo?.pendingApplications, to: "/coordinator/host-training-establishments?tab=applicants", Icon: Send },
  ];

  return (
    <section aria-labelledby="todo-title" className="mb-4 rounded-xl border bg-card p-4">
      <h2 id="todo-title" className="mb-3 text-sm font-semibold">To do</h2>
      <div className="grid grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-4">
        {items.map((i) => (
          <KpiCard key={i.metric} metric={i.metric} icon={i.Icon} href={i.to} value={i.count === undefined ? "–" : String(i.count)}
            attention={(i.count ?? 0) > 0} className="p-3" />
        ))}
      </div>
    </section>
  );
}
