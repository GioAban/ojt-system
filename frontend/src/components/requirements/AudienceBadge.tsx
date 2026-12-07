import { Mars, Venus } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { audienceBadge, audienceOf } from "@/lib/audience";

/** Batch 21: "Female only" / "Male only"; walang ipinapakita para sa Everyone */
export function AudienceBadge({ value, className }: { value: string | null | undefined; className?: string }) {
  const label = audienceBadge(value);
  if (!label) return null;
  const Icon = audienceOf(value) === "FEMALE" ? Venus : Mars;
  return (
    <Badge variant="outline" className={className}>
      <Icon aria-hidden className="h-3.5 w-3.5" />
      {label}
    </Badge>
  );
}
