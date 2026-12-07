import { CircleMinus, Paperclip } from "lucide-react";
import { cn } from "@/lib/utils";
import { NOT_REQUIRED_CONFIG } from "@/components/tracking/statusConfig";

interface Props {
  title: string;
  /** May naiwang ipinasa (bago binago ang kasarian o ang "Who needs this?"): mabubuksan, mababasa lang */
  hasWork: boolean;
  onView: () => void;
  /** Mas malaki para sa phone (pill) */
  pill?: boolean;
}

/** Batch 21: "N/A" sa Tracking: walang status na mapapalitan; hindi kasama sa bilang at sa mga filter */
export function NotRequiredCell({ title, hasWork, onView, pill = false }: Props) {
  const label = `${title}: ${NOT_REQUIRED_CONFIG.title}${hasWork ? ". Work turned in earlier is kept. Open to view" : ""}`;
  const className = cn(
    "inline-flex items-center gap-1 border font-medium",
    NOT_REQUIRED_CONFIG.chipClass,
    pill
      ? "h-11 max-w-[11rem] shrink-0 snap-start rounded-full px-3 text-xs"
      : "h-6 w-full min-w-max rounded-md px-1.5 text-[11px] pointer-coarse:h-8",
  );
  const content = (
    <>
      <CircleMinus aria-hidden className="h-3.5 w-3.5 shrink-0" />
      <span className={pill ? "truncate" : "shrink-0"}>{pill ? title : NOT_REQUIRED_CONFIG.label}</span>
      {pill && <span className="shrink-0">· {NOT_REQUIRED_CONFIG.label}</span>}
      {hasWork && <Paperclip aria-hidden className="h-3 w-3 shrink-0" />}
    </>
  );
  if (!hasWork) {
    return (
      <span role="img" aria-label={label} title={label} className={className}>
        {content}
      </span>
    );
  }
  return (
    <button type="button" aria-label={label} title={label} onClick={onView} className={cn(className, "hover:brightness-95 dark:hover:brightness-125")}>
      {content}
    </button>
  );
}
