import type { ReactNode } from "react";
import { ARCHIVED_COORDINATOR, ARCHIVED_STUDENT, ARCHIVED_TITLE } from "@/lib/archivedSemester";

/** Ang laman ng banner (hiwalay para masubok nang walang server) */
export function ArchivedSemesterNotice({ role, icon }: { role: "COORDINATOR" | "STUDENT"; icon?: ReactNode }) {
  return (
    <div
      role="status"
      className="flex items-start gap-2 border-b border-sky-500/30 bg-sky-500/10 px-4 py-2 text-sm text-sky-900 sm:px-6 dark:text-sky-200"
    >
      {icon}
      <p className="min-w-0 flex-1">
        <span className="font-medium">{ARCHIVED_TITLE}</span>{" "}
        {role === "STUDENT" ? ARCHIVED_STUDENT : ARCHIVED_COORDINATOR}
      </p>
    </div>
  );
}
