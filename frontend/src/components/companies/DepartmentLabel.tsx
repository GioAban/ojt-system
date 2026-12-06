import { isPlaceholderDepartment, NO_DEPARTMENT_YET } from "@/lib/companyDepartments";

/**
 * Batch 17: ang department sa screen. "—" kapag company lang (o wala); amber ang "No department yet"
 * (nasa N/A pa ang student pero may department na ang company).
 */
export function DepartmentLabel({ name }: { name: string | null | undefined }) {
  if (name === NO_DEPARTMENT_YET) {
    return <span className="font-medium text-amber-700 dark:text-amber-400">{NO_DEPARTMENT_YET}</span>;
  }
  if (isPlaceholderDepartment(name)) return <span className="text-muted-foreground">—</span>;
  return <>{name}</>;
}
