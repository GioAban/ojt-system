import { Archive } from "lucide-react";
import { useSemesterReadOnly } from "@/hooks/useSemesterReadOnly";
import { ArchivedSemesterNotice } from "@/components/ArchivedSemesterNotice";

/** Batch 24: banner sa ilalim ng top nav kapag naka-archive ang semester (read-only ang pahina) */
export function ArchivedSemesterBanner() {
  const { readOnly, role } = useSemesterReadOnly();
  if (!readOnly || role === "OTHER") return null;
  return <ArchivedSemesterNotice role={role} icon={<Archive className="h-4 w-4 shrink-0" aria-hidden="true" />} />;
}
