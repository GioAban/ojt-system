import {
  Archive,
  ArchiveRestore,
  CheckCircle2,
  Ellipsis,
  Paperclip,
  Pencil,
  Plus,
  UserRound,
} from "lucide-react";
import { cn } from "@/lib/utils";
import { ContactText } from "@/components/ContactText";
import { SkillChips } from "@/components/skills/SkillChips";
import { stackedTable } from "@/lib/responsive";
import { isApproved, supervisorMissing } from "@/lib/company";
import type { CompanyItem, DepartmentItem, ListingRow } from "@/types/company";
import {
  ApprovalBadge,
  ArchivedBadge,
  DepartmentSupervisorLines,
  MoaInfo,
  SlotsMeter, SupervisorMissingBadge } from "@/components/companies/parts";
import { Badge } from "@/components/ui/badge";
import { Button, buttonVariants } from "@/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

interface CompanyListingProps {
  rows: ListingRow[];
  offset: number;
  onEditCompany: (company: CompanyItem) => void;
  onArchiveCompany: (company: CompanyItem) => void;
  onAddDepartment: (company: CompanyItem) => void;
  onEditDepartment: (company: CompanyItem, department: DepartmentItem) => void;
  onToggleApproval: (company: CompanyItem, department: DepartmentItem) => void;
  onArchiveDepartment: (
    company: CompanyItem,
    department: DepartmentItem,
  ) => void;
  onManageMoa: (company: CompanyItem, department: DepartmentItem) => void;
  /** Batch 11: listahan ng deployed sa company */
  onShowDeployed: (company: CompanyItem) => void;
}

const CELL = "whitespace-normal align-top";

export function CompanyListing({
  rows,
  offset,
  onEditCompany,
  onArchiveCompany,
  onAddDepartment,
  onEditDepartment,
  onToggleApproval,
  onArchiveDepartment,
  onManageMoa,
  onShowDeployed,
}: CompanyListingProps) {
  return (
    <Table className={cn("text-sm md:min-w-[1200px]", stackedTable)}>
      <TableHeader>
        <TableRow>
          <TableHead className="w-10">#</TableHead>
          <TableHead>Company</TableHead>
          <TableHead>Department</TableHead>
          <TableHead>Supervisor</TableHead>
          <TableHead>MOA</TableHead>
          <TableHead>Signed MOA</TableHead>
          <TableHead>Slots</TableHead>
          <TableHead>Deployed</TableHead>
          <TableHead className="w-12 text-right">Actions</TableHead>
        </TableRow>
      </TableHeader>

      <TableBody>
        {rows.map((row, index) => {
          const { company, department: d } = row;
          const dimmed = company.archived || Boolean(d?.archived);
          const editable = Boolean(d) && !d!.archived && !company.archived;
          const frozen = company.archived || Boolean(d?.archived);
          const fileCount = d?.moaFiles.length ?? 0;

          return (
            <TableRow key={row.key} className={cn(dimmed && "opacity-60")}>
              <TableCell className={cn(CELL, "text-muted-foreground max-md:hidden")}>
                {offset + index + 1}
              </TableCell>

              {/* Company */}
              <TableCell className={cn(CELL, "max-md:pr-10!")}>
                <div className="flex flex-wrap items-center gap-2">
                  <span className="font-medium">{company.name}</span>
                  {company.nature && (
                    <Badge variant="secondary">{company.nature}</Badge>
                  )}
                  {company.archived && <ArchivedBadge />}
                  {supervisorMissing(company) && <SupervisorMissingBadge />}
                </div>
                <p className="mt-1 text-xs text-muted-foreground">
                  {company.address}
                </p>
                <ContactText value={company.contactNumber} className="mt-0.5 text-xs text-muted-foreground" />
                {company.skills.length > 0 && (
                  <div className="mt-2">
                    <SkillChips skills={company.skills} collapseAfter={4} />
                  </div>
                )}
              </TableCell>

              {/* Department */}
              <TableCell data-label="Department" className={CELL}>
                {d ? (
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-medium">
                      {d.name ?? "Unnamed department"}
                    </span>
                    <ApprovalBadge status={d.status} />
                    {d.archived && <ArchivedBadge />}
                  </div>
                ) : (
                  <div className="flex flex-col items-start gap-2">
                    <span className="text-xs text-muted-foreground">
                      No departments yet
                    </span>
                    {!company.archived && (
                      <Button
                        type="button"
                        size="sm"
                        variant="outline"
                        onClick={() => onAddDepartment(company)}
                      >
                        <Plus className="h-3.5 w-3.5" />
                        Add department
                      </Button>
                    )}
                  </div>
                )}
              </TableCell>

              {/* Supervisor */}
              <TableCell data-label="Supervisor" className={CELL}>
                {d ? (
                  <DepartmentSupervisorLines company={company} d={d} />
                ) : (
                  <div className="flex flex-col gap-1 text-xs">
                    <span className="inline-flex items-center gap-1.5 text-sm">
                      <UserRound className="h-3.5 w-3.5 shrink-0 text-muted-foreground" />
                      {company.supervisorName || "—"}
                    </span>
                    {company.supervisorPosition && (
                      <span className="text-muted-foreground">
                        {company.supervisorPosition}
                      </span>
                    )}
                    <span className="text-muted-foreground">
                      Company supervisor
                    </span>
                  </div>
                )}
              </TableCell>

              {/* MOA */}
              <TableCell data-label="MOA" className={CELL}>
                {d ? (
                  <MoaInfo start={d.moaStart} expiration={d.moaExpiration} />
                ) : (
                  <span className="text-muted-foreground">—</span>
                )}
              </TableCell>

              {/* Signed MOA */}
              <TableCell data-label="Signed MOA" className={CELL}>
                {!d || (frozen && fileCount === 0) ? (
                  <span className="text-muted-foreground">—</span>
                ) : (
                  <Button
                    type="button"
                    size="sm"
                    variant={fileCount > 0 ? "outline" : "ghost"}
                    title={d.moaFiles.map((f) => f.name).join("\n")}
                    onClick={() => onManageMoa(company, d)}
                  >
                    <Paperclip className="h-3.5 w-3.5" />
                    {fileCount > 0
                      ? `${fileCount} file${fileCount === 1 ? "" : "s"}`
                      : "Upload"}
                  </Button>
                )}
              </TableCell>

              {/* Slots */}
              <TableCell data-label="Slots" className={CELL}>
                {d ? (
                  <SlotsMeter filled={d.filled} slots={d.slots} />
                ) : (
                  <span className="text-muted-foreground">—</span>
                )}
              </TableCell>

              {/* Deployed + Completed ngayon (department); bubukas ang listahan ng company */}
              <TableCell data-label="Deployed" className={CELL}>
                {d ? (
                  <Button type="button" variant="link" size="sm" className="h-auto p-0 tabular-nums"
                    onClick={() => onShowDeployed(company)} aria-label={`${d.deployed} deployed. Show students at ${company.name}`}>
                    {d.deployed}
                  </Button>
                ) : (
                  <span className="text-muted-foreground">—</span>
                )}
              </TableCell>

              {/* Actions */}
              <TableCell className="text-right align-top max-md:absolute max-md:top-2 max-md:right-2 max-md:w-auto! max-md:p-0!">
                <DropdownMenu>
                  <DropdownMenuTrigger
                    className={buttonVariants({
                      variant: "ghost",
                      size: "icon",
                    })}
                    aria-label="Row actions"
                  >
                    <Ellipsis className="h-4 w-4" />
                  </DropdownMenuTrigger>
                  <DropdownMenuContent align="end">
                    {d && editable && (
                      <>
                        <DropdownMenuItem
                          className="gap-2"
                          onClick={() => onEditDepartment(company, d)}
                        >
                          <Pencil className="h-4 w-4" />
                          Edit department
                        </DropdownMenuItem>
                        <DropdownMenuItem
                          className="gap-2"
                          onClick={() => onToggleApproval(company, d)}
                        >
                          <CheckCircle2 className="h-4 w-4" />
                          {isApproved(d.status) ? "Mark as pending" : "Approve"}
                        </DropdownMenuItem>
                      </>
                    )}

                    {d && (
                      <DropdownMenuItem
                        className="gap-2"
                        onClick={() => onManageMoa(company, d)}
                      >
                        <Paperclip className="h-4 w-4" />
                        Signed MOA files
                      </DropdownMenuItem>
                    )}

                    {d && !company.archived && (
                      <DropdownMenuItem
                        className="gap-2"
                        onClick={() => onArchiveDepartment(company, d)}
                      >
                        {d.archived ? (
                          <ArchiveRestore className="h-4 w-4" />
                        ) : (
                          <Archive className="h-4 w-4" />
                        )}
                        {d.archived
                          ? "Restore department"
                          : "Archive department"}
                      </DropdownMenuItem>
                    )}

                    {d && <DropdownMenuSeparator />}

                    {!company.archived && (
                      <>
                        <DropdownMenuItem
                          className="gap-2"
                          onClick={() => onAddDepartment(company)}
                        >
                          <Plus className="h-4 w-4" />
                          Add department
                        </DropdownMenuItem>
                        <DropdownMenuItem
                          className="gap-2"
                          onClick={() => onEditCompany(company)}
                        >
                          <Pencil className="h-4 w-4" />
                          Edit company
                        </DropdownMenuItem>
                      </>
                    )}

                    <DropdownMenuItem
                      className="gap-2"
                      onClick={() => onArchiveCompany(company)}
                    >
                      {company.archived ? (
                        <ArchiveRestore className="h-4 w-4" />
                      ) : (
                        <Archive className="h-4 w-4" />
                      )}
                      {company.archived ? "Restore company" : "Archive company"}
                    </DropdownMenuItem>
                  </DropdownMenuContent>
                </DropdownMenu>
              </TableCell>
            </TableRow>
          );
        })}
      </TableBody>
    </Table>
  );
}
