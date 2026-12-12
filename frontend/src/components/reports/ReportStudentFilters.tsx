import { useMemo } from "react";
import { Filter } from "lucide-react";
import { SelectField } from "@/components/reports/settings/ReportSettingsSidebar";
import { describeReportStudentFilters, reportStudentFilterOptions } from "@/lib/reportStudentFilters";
import { filtersActive, type StudentFilterValue } from "@/lib/studentFilters";
import { cn } from "@/lib/utils";
import type { ReportSource } from "@/types/reports";

/** Subject code at Sex at birth sa "Data and filters" ng isang printable list (naka-save sa report) */
export function ReportStudentFilters({ source, value, onChange }: {
  source: ReportSource;
  value: StudentFilterValue;
  onChange: (next: StudentFilterValue) => void;
}) {
  const options = useMemo(() => reportStudentFilterOptions(source, value), [source, value]);
  return (
    <>
      <SelectField
        label="Subject code"
        value={value.subject}
        options={options.subject}
        onChange={(subject) => onChange({ ...value, subject })}
      />
      <SelectField
        label="Sex at birth"
        value={value.sex}
        options={options.sex}
        onChange={(sex) => onChange({ ...value, sex })}
        hint="These two use each student's current record. Editing a Subject code or Sex at birth cell in this report doesn't change who is shown."
      />
    </>
  );
}

/** "Filtered: Subject code: C223-C224 · Sex at birth: Female" sa screen lang (hindi napi-print) */
export function ReportFilterChip({ value, className }: { value: StudentFilterValue; className?: string }) {
  if (!filtersActive(value)) return null;
  const text = describeReportStudentFilters(value);
  return (
    <span
      role="status"
      title={`Filtered: ${text}`}
      className={cn(
        "inline-flex w-fit min-w-0 max-w-full items-center gap-1 rounded-xl border border-primary/30 bg-primary/5 px-2.5 py-1 text-xs font-medium text-foreground print:hidden",
        className,
      )}
    >
      <Filter className="h-3 w-3 shrink-0 self-start mt-0.5 sm:self-center sm:mt-0" aria-hidden />
      {/* Sa telepono ay bumababa sa susunod na linya; sa mas malapad ay pinuputol (buo sa title) */}
      <span className="min-w-0 sm:truncate">Filtered: {text}</span>
    </span>
  );
}
