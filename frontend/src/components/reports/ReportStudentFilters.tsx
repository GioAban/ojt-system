import { useMemo } from "react";
import { Filter, PenLine } from "lucide-react";
import { SelectField } from "@/components/reports/settings/ReportSettingsSidebar";
import { describeReportStudentFilters, reportStudentFilterOptions } from "@/lib/reportStudentFilters";
import { filtersActive, type StudentFilterValue } from "@/lib/studentFilters";
import { cn } from "@/lib/utils";
import type { ReportSource } from "@/types/reports";

/** Paliwanag sa ilalim ng mga filter ng printable list */
const LIST_HINT = "These two use each student's current record. Editing a Subject code or Sex at birth cell in this report doesn't change who is shown.";

/** Subject code at Sex at birth sa "Data and filters" ng isang report (naka-save sa report) */
export function ReportStudentFilters({ source, value, onChange, hint = LIST_HINT }: {
  source: ReportSource;
  value: StudentFilterValue;
  onChange: (next: StudentFilterValue) => void;
  /** Ibang paliwanag (hal. Annex D, na walang column ng Subject code) */
  hint?: string;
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
        hint={hint}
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

/**
 * Annex D: may filter ng Subject code o Sex at birth at may mga row na tina-type sa report (walang student sa
 * system). Hindi sila sakop ng filter at ipinapakita pa rin; sinasabi ito sa screen (hindi napi-print).
 */
export function TypedRowsNotice({ value, count, className }: { value: StudentFilterValue; count: number; className?: string }) {
  if (!filtersActive(value) || count <= 0) return null;
  const text = count === 1
    ? "1 typed row is not covered by the filter and is still shown."
    : `${count} typed rows are not covered by the filter and are still shown.`;
  return (
    <p
      role="note"
      className={cn(
        "flex w-fit max-w-full items-start gap-1.5 rounded-xl border border-[var(--chart-3)]/40 bg-[var(--chart-3)]/10 px-2.5 py-1.5 text-xs text-foreground print:hidden",
        className,
      )}
    >
      <PenLine className="mt-0.5 h-3 w-3 shrink-0" aria-hidden />
      <span>{text}</span>
    </p>
  );
}
