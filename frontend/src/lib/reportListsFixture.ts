// Gawa-gawang datos para sa mga test ng printable lists (Subject code at Sex at birth). Para sa test lang.

import type { ListStudent, ReportContext, ReportSource, ReportStudent, TrackingStatus } from "@/types/reports";

export const FIXTURE_CONTEXT: ReportContext = {
  semesterId: 8, semesterName: "1st Semester 2026-2027", term: "1st Semester", schoolYear: "2026-2027",
  hei: "Urdaneta City University", address: "Urdaneta City", collegeName: "CITE", collegeAbbreviation: "CITE",
  collegeLogoPath: "", programName: "BS Information Technology", programAbbreviation: "BSIT",
  defaults: {
    prepared: { name: "A", title: "OJT Coordinator" }, programHead: { name: "B", title: "Program Head" },
    dean: { name: "C", title: "Dean" }, chair: { name: "D", title: "Chair" },
  },
  savedSignatories: null,
};

interface Spec {
  id: number;
  last: string;
  first: string;
  sex: string;
  subject: string;
  course: string;
  status: string;
  company: number | null;
  year?: string;
}

/** May iba't ibang anyo ng Subject code at Sex at birth (maliit na titik, espasyo, "F", blangko) */
export const FIXTURE_SPECS: Spec[] = [
  { id: 1, last: "Abad", first: "Ana", sex: "Female", subject: "C223-C224", course: "IT 4A", status: "Deployed", company: 1 },
  { id: 2, last: "Bautista", first: "Ben", sex: "Male", subject: "C223-C224", course: "IT 4A", status: "Deployed", company: 1 },
  { id: 3, last: "Cruz", first: "Carla", sex: "F", subject: "c223-c224 ", course: "IT 4A", status: "Completed", company: 2 },
  { id: 4, last: "Dela Cruz", first: "Dan", sex: "male", subject: "C225", course: "IT 4B", status: "Approved", company: null },
  { id: 5, last: "Estrada", first: "Ella", sex: "", subject: "C225", course: "IT 4B", status: "Deployed", company: 2 },
  { id: 6, last: "Fernandez", first: "Fe", sex: "Female", subject: "", course: "IT 4B", status: "For Approval", company: null },
  { id: 7, last: "Garcia", first: "Gio", sex: "Male", subject: "", course: "", status: "", company: null },
  { id: 8, last: "Hernandez", first: "Hana", sex: "Female", subject: "C226", course: "IT 4C", status: "Deployed", company: 1 },
  { id: 9, last: "Ignacio", first: "Ivan", sex: "", subject: "C226", course: "IT 4C", status: "Approved", company: 2 },
  { id: 10, last: "Jimenez", first: "Joy", sex: "Female", subject: "C225", course: "IT 4B", status: "Completed", company: 1 },
];

const STATUSES: TrackingStatus[] = ["CHECKED", "FOR_CHECKING", "INVALID", "ASSIGNED"];

function reportStudent(s: Spec): ReportStudent {
  return {
    id: s.id, lastname: s.last, firstname: s.first, middleInitial: s.id % 3 === 0 ? "M" : "", program: "BSIT",
    year: s.year ?? "4th Year", gender: s.sex, status: s.status,
    startDate: s.company === null ? "" : "2026-08-1" + (s.id % 9), endDate: s.status === "Completed" ? "2026-11-20" : "",
    departmentId: s.company === null ? null : s.company * 10, companyId: s.company,
    contact: `0917000000${s.id % 10}`, email: `s${s.id}@example.test`, birthday: "2004-01-0" + ((s.id % 9) + 1),
    address: "Urdaneta City", parent: "", guardian: "", hasAccount: true,
  };
}

function listStudent(s: Spec): ListStudent {
  return {
    id: s.id, studentNumber: `26-${1000 + s.id}`, subjectCode: s.course, ojtSubjectCode: s.subject,
    contacts: `0917000000${s.id % 10}`, renderedHours: s.id * 31.5, requiredHours: s.id === 7 ? null : 486,
    midtermStatus: STATUSES[s.id % 4], midtermOpen: s.id % 2 === 0, midtermStarted: s.id % 3 === 0,
    midtermScore: STATUSES[s.id % 4] === "CHECKED" ? 80 + s.id : null,
    finalStatus: STATUSES[(s.id + 1) % 4], finalOpen: s.id % 2 === 1, finalStarted: false,
    finalScore: STATUSES[(s.id + 1) % 4] === "CHECKED" ? 70 + s.id * 2 : null,
    requirementStatuses: { "501": STATUSES[s.id % 4], "502": STATUSES[(s.id + 2) % 4] },
    notRequired: s.id === 4 ? [502] : [],
  };
}

/** Ang datos mula sa system (gaya ng GET /coordinator/reports/source) */
export function fixtureSource(specs: Spec[] = FIXTURE_SPECS): ReportSource {
  return {
    context: FIXTURE_CONTEXT,
    data: {
      students: specs.map(reportStudent),
      companies: [
        { id: 1, name: "Armada Logics", address: "La Union" },
        { id: 2, name: "Bayan Systems", address: "Dagupan" },
      ],
      departments: [
        { id: 10, companyId: 1, name: "IT", supervisor: "Rosa Lim", supervisorPosition: "IT Head", slots: 5, students: 0 },
        { id: 20, companyId: 2, name: "N/A", supervisor: "Leo Tan", supervisorPosition: "Manager", slots: 5, students: 0 },
      ],
      archivedCount: 0,
    },
    lists: {
      requirements: [
        { id: 501, title: "Resume", type: "initial" },
        { id: 502, title: "Narrative report", type: "post", appliesTo: "ALL" },
      ],
      students: specs.map(listStudent),
      sections: [...new Set(specs.map((s) => s.course).filter(Boolean))].sort(),
    },
  };
}
