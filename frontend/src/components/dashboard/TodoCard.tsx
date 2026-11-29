import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { Building2, ClipboardCheck, Send, UserPlus } from "lucide-react";
import api from "@/lib/api";
import { useOnRefresh } from "@/lib/refresh";
import { useStreamHint } from "@/lib/eventStream";
import { cn } from "@/lib/utils";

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

  const items = [
    { label: "Waiting for checking", count: todo?.forChecking, to: "/coordinator/tracking?need=checking", Icon: ClipboardCheck },
    { label: "Registrations to approve", count: todo?.pendingRegistrations, to: "/coordinator/students?tab=registrations", Icon: UserPlus },
    { label: "Company requests", count: requests ?? undefined, to: "/coordinator/host-training-establishments?tab=requests", Icon: Building2 },
    { label: "Applications to accept", count: todo?.pendingApplications, to: "/coordinator/host-training-establishments?tab=applicants", Icon: Send },
  ];

  return (
    <section aria-labelledby="todo-title" className="mb-4 rounded-xl border bg-card p-4">
      <h2 id="todo-title" className="mb-3 text-sm font-semibold">To do</h2>
      <div className="grid grid-cols-2 gap-2 lg:grid-cols-4">
        {items.map((i) => (
          <Link
            key={i.label}
            to={i.to}
            className={cn(
              "flex min-w-0 items-center gap-3 rounded-lg border p-3 outline-none transition hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring",
              (i.count ?? 0) > 0 && "border-amber-500/40 bg-amber-500/5",
            )}
          >
            <i.Icon className="h-5 w-5 shrink-0 text-muted-foreground" aria-hidden="true" />
            <span className="min-w-0">
              <span className="block text-lg font-semibold tabular-nums leading-tight">{i.count ?? "–"}</span>
              <span className="block text-xs text-muted-foreground">{i.label}</span>
            </span>
          </Link>
        ))}
      </div>
    </section>
  );
}
