export interface Coordinator {
  id: number;
  userId: number;
  fullname: string;
  email: string;
  programId: number;
  programName: string;
  programAbbreviation: string;
  programArchived: boolean;
  collegeAbbreviation: string;
  /** Batch 24: iisang uri ng coordinator; ito lang ang natira sa dating "type" */
  canEditSkills: boolean;
  employeeNumber: string;
  professionalTitles: string | null;
  isArchived: boolean;
  studentsCount: number;
  createdAt: string | null;
}
