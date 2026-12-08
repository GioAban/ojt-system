import { useEffect, useState } from "react";
import api from "@/lib/api";
import { cn } from "@/lib/utils";
import { historyTime } from "@/lib/unsubmit";
import type { HistoryLine } from "@/types/studentProfile";

/**
 * Batch 30: ang kasaysayan ng turn in / unsubmit / resubmit ng isang student sa isang gawain (coordinator side).
 * Walang ipinapakita kapag wala pa (o hindi makuha); hindi nito hinaharangan ang ibang bahagi ng pahina.
 */
export function SubmissionHistoryList({
  scope,
  refId,
  studentId,
}: {
  scope: "requirement" | "weekly" | "dtr";
  refId: number;
  studentId: number;
}) {
  const [lines, setLines] = useState<HistoryLine[]>([]);

  useEffect(() => {
    let alive = true;
    api
      .get<HistoryLine[]>("/coordinator/submission-history", { params: { scope, refId, studentId } })
      .then((res) => alive && setLines(Array.isArray(res.data) ? res.data : []))
      .catch(() => alive && setLines([]));
    return () => {
      alive = false;
    };
  }, [scope, refId, studentId]);

  if (lines.length === 0) return null;
  return (
    <div className="mt-5">
      <p className="mb-1 text-xs font-medium text-muted-foreground">History</p>
      <ul className="flex flex-col gap-1 text-xs text-muted-foreground" aria-label="History">
        {lines.map((h, i) => (
          <li key={i} className={cn(h.wasChecked && "text-amber-700 dark:text-amber-400")}>
            {h.label}
            {h.at && <span> · {historyTime(h.at)}</span>}
          </li>
        ))}
      </ul>
    </div>
  );
}
