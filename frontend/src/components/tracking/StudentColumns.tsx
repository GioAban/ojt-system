import { courseLine } from "@/lib/courseLine";
import { CircleDashed } from "lucide-react";
import { cn } from "@/lib/utils";
import { SelectBox } from "@/components/tracking/SelectBox";
import { TableCell, TableHead } from "@/components/ui/table";

export const SELECT_COL = 36;
export const STUDENT_COLS = {
  num: 32,
  student: 112,
  name: 176,
  code: 108,
} as const;
export const STUDENT_COLS_WIDTH =
  STUDENT_COLS.num +
  STUDENT_COLS.student +
  STUDENT_COLS.name +
  STUDENT_COLS.code;

function offsets(selectable: boolean) {
  const base = selectable ? SELECT_COL : 0;
  return {
    num: base,
    student: base + STUDENT_COLS.num,
    name: base + STUDENT_COLS.num + STUDENT_COLS.student,
  };
}

export interface StudentIdentity {
  /** Batch 16: Student.accountDisplay (wala sa ibang listahan) */
  accountState?: string | null;
  /** Batch 16: Subject code (hal. C223-C224); ipinapakita sa tabi ng Course code */
  ojtSubjectCode?: string | null;
  studentNumber: string;
  firstname: string;
  lastname: string;
  middleInitial: string | null;
  subjectCode: string;
}

export interface HeadSelection {
  checked: boolean;
  indeterminate: boolean;
  onChange: (checked: boolean) => void;
}

export interface RowSelectionProps {
  checked: boolean;
  onChange: () => void;
}

/** Batch 14: maliit na tanda sa makitid na cell; ang buong teksto ay nasa tooltip at sa screen reader */
export function NotRegisteredMark() {
  return (
    <span title="Not registered: added by you, no account yet" className="inline-flex shrink-0 text-muted-foreground">
      <CircleDashed className="h-3.5 w-3.5" aria-hidden />
      <span className="sr-only">Not registered.</span>
    </span>
  );
}

export function formatStudentName(s: StudentIdentity) {
  const initial = s.middleInitial ? ` ${s.middleInitial}.` : "";
  return `${s.lastname}, ${s.firstname}${initial}`;
}

export function StudentColGroup({
  selectable = false,
}: {
  selectable?: boolean;
}) {
  return (
    <>
      {selectable && <col style={{ width: SELECT_COL }} />}
      <col style={{ width: STUDENT_COLS.num }} />
      <col style={{ width: STUDENT_COLS.student }} />
      <col style={{ width: STUDENT_COLS.name }} />
      <col style={{ width: STUDENT_COLS.code }} />
    </>
  );
}

interface StudentHeadCellsProps {
  className?: string;
  selection?: HeadSelection;
}

export function StudentHeadCells({
  className,
  selection,
}: StudentHeadCellsProps) {
  const left = offsets(Boolean(selection));
  const base = "sticky z-[1] bg-card px-2 pb-2 align-bottom";
  // Sa telepono, pangalan lang ang nakapirmi para may lugar pa ang ibang column
  const loose = "max-md:static";

  return (
    <>
      {selection && (
        <TableHead className={cn(base, loose, className)} style={{ left: 0 }}>
          <SelectBox
            checked={selection.checked}
            indeterminate={selection.indeterminate}
            label="Select all students on this page"
            onChange={selection.onChange}
          />
        </TableHead>
      )}
      <TableHead className={cn(base, loose, className)} style={{ left: left.num }}>
        #
      </TableHead>
      <TableHead className={cn(base, loose, className)} style={{ left: left.student }}>
        Student
      </TableHead>
      <TableHead
        className={cn(base, "shadow-[1px_0_0_0_var(--border)] max-md:left-0!", className)}
        style={{ left: left.name }}
      >
        Name
      </TableHead>
      <TableHead className={cn("px-2 pb-2 align-bottom", className)}>
        Course · Subject
      </TableHead>
    </>
  );
}

interface StudentCellsProps {
  number: number;
  student: StudentIdentity;
  selection?: RowSelectionProps;
  /** Kapag mayroon: ang pangalan ay button na bubukas sa buod ng student */
  onOpen?: () => void;
}

export function StudentCells({
  number,
  student,
  selection,
  onOpen,
}: StudentCellsProps) {
  const left = offsets(Boolean(selection));
  const name = formatStudentName(student);
  const bg = selection?.checked ? "bg-muted" : "bg-card";

  return (
    <>
      {selection && (
        <TableCell
          className={cn("sticky z-[1] px-2 py-0 max-md:static", bg)}
          style={{ left: 0 }}
        >
          <SelectBox
            checked={selection.checked}
            label={`Select ${name}`}
            onChange={selection.onChange}
          />
        </TableCell>
      )}
      <TableCell
        className={cn("sticky z-[1] px-2 py-0 text-muted-foreground max-md:static", bg)}
        style={{ left: left.num }}
      >
        {number}
      </TableCell>
      <TableCell
        className={cn("sticky z-[1] truncate px-2 py-0 max-md:static", bg)}
        style={{ left: left.student }}
        title={student.studentNumber}
      >
        {student.studentNumber}
      </TableCell>
      <TableCell
        className={cn(
          "sticky z-[1] truncate px-2 py-0 font-medium shadow-[1px_0_0_0_var(--border)] max-md:left-0!",
          bg,
        )}
        style={{ left: left.name }}
        title={name}
      >
        <span className="flex min-w-0 items-center gap-1">
          {student.accountState === "NOT_REGISTERED" && <NotRegisteredMark />}
          {onOpen ? (
            <button
              type="button"
              onClick={onOpen}
              className="max-w-full truncate text-left hover:underline focus-visible:underline focus-visible:outline-none"
              aria-label={`View ${name}${student.accountState === "NOT_REGISTERED" ? " (not registered)" : ""}`}
            >
              {name}
            </button>
          ) : (
            <span className="truncate">{name}</span>
          )}
        </span>
      </TableCell>
      <TableCell
        className="truncate px-2 py-0"
        title={courseLine(student)}
      >
        {student.subjectCode}
        {student.ojtSubjectCode?.trim() && <span className="text-muted-foreground"> · {student.ojtSubjectCode}</span>}
      </TableCell>
    </>
  );
}
