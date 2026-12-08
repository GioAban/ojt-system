import type { ReactNode } from "react";
import { Lock } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";

export interface ManagedField {
  label: string;
  value: ReactNode;
  /** Maikling dahilan sa ilalim (hal. "Your email is how you sign in.") */
  note?: string;
}

/**
 * Batch 27: mga halagang hindi nababago sa Profile (may lock at dahilan), gaya ng "Assigned to you" ng student.
 * reason = sino ang nagbabago nito.
 */
export function ManagedFieldsCard({ title, reason, fields }: { title: string; reason: string; fields: ManagedField[] }) {
  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2 text-base">
          <Lock className="h-4 w-4 text-muted-foreground" aria-hidden /> {title}
        </CardTitle>
        <p className="text-xs text-muted-foreground">{reason}</p>
      </CardHeader>
      <CardContent>
        <dl className="grid gap-3">
          {fields.map((f) => (
            <div key={f.label} className="min-w-0">
              <dt className="flex items-center gap-1 text-xs text-muted-foreground">
                {f.label}
                <Lock className="h-3 w-3" aria-label="Can't be changed here" />
              </dt>
              <dd className="break-words text-sm font-medium [overflow-wrap:anywhere]">
                {f.value || <span className="font-normal text-muted-foreground">—</span>}
              </dd>
              {f.note && <p className="mt-0.5 text-xs text-muted-foreground">{f.note}</p>}
            </div>
          ))}
        </dl>
      </CardContent>
    </Card>
  );
}
