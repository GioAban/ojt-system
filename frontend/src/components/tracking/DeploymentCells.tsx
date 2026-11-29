import { CalendarClock, CalendarRange } from "lucide-react";
import { formatDeployed } from "@/lib/dates";
import type { TrackingStudent } from "@/types/tracking";

const DEPLOYED = ["deployed", "completed"];

/** "Jul 1" o "Jul 1, 2026" */
function shortDate(value: string | null | undefined, withYear: boolean) {
  if (!value) return null;
  const [y, m, d] = value.slice(0, 10).split("-").map(Number);
  const date = new Date(y, m - 1, d);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleDateString("en-PH", { month: "short", day: "numeric", ...(withYear ? { year: "numeric" } : {}) });
}

/** Petsa at oras ng pag-deploy; Deployed o Completed lang ang may ganito (puwedeng baguhin) */
export function DeployedOnCell({ student, onEdit }: { student: TrackingStudent; onEdit: () => void }) {
  if (!DEPLOYED.includes(student.status.trim().toLowerCase())) {
    return <span className="text-muted-foreground">—</span>;
  }
  const label = student.deployedAt ? formatDeployed(student.deployedAt) : "Set date";
  return (
    <button
      type="button"
      onClick={onEdit}
      title="Edit the deploy date and time"
      className="inline-flex h-7 max-w-full items-center gap-1.5 truncate rounded-md px-1.5 text-left text-xs hover:bg-muted focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring pointer-coarse:h-11"
    >
      <CalendarClock className="h-3.5 w-3.5 shrink-0 text-muted-foreground" />
      <span className={student.deployedAt ? "truncate" : "truncate text-muted-foreground"}>{label}</span>
    </button>
  );
}

/** Period of training: "Jan 6 – Apr 30, 2026"; puwedeng baguhin kahit blangko pa */
export function TrainingPeriodCell({ student, onEdit }: { student: TrackingStudent; onEdit: () => void }) {
  const from = student.trainingFrom ?? null;
  const to = student.trainingTo ?? null;
  const sameYear = from && to && from.slice(0, 4) === to.slice(0, 4);
  const text = from || to
    ? `${shortDate(from, !sameYear) ?? "?"} – ${shortDate(to, true) ?? "?"}`
    : "Set period";
  return (
    <button
      type="button"
      onClick={onEdit}
      title="Edit the period of training"
      className="inline-flex h-7 max-w-full items-center gap-1.5 truncate rounded-md px-1.5 text-left text-xs hover:bg-muted focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring pointer-coarse:h-11"
    >
      <CalendarRange className="h-3.5 w-3.5 shrink-0 text-muted-foreground" />
      <span className={from || to ? "truncate" : "truncate text-muted-foreground"}>{text}</span>
    </button>
  );
}
