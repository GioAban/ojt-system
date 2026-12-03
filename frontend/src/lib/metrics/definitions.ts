import {
  HEATMAP_WEEKS, HIGH_PROGRESS, HOURS_BUCKETS, INACTIVE_DAYS, LOW_PROGRESS, PROGRESS_BUCKETS, SCORE_BUCKETS, TOP_COMPANIES,
} from "@/lib/metrics/constants";

/**
 * ISANG pinagkukunan ng paliwanag ng bawat numero at chart sa Dashboard at Analytics (ang "!" na button).
 * Bawat card ay kumukuha ng pamagat at paliwanag dito ayon sa id, kaya hindi puwedeng gumawa ng card na walang
 * paliwanag (TypeScript) at hindi naiiba ang paliwanag sa kuwenta. Sinuri laban sa mga query sa backend
 * (CoordinatorDashboardController, CoordinatorTodoController, AnalyticsService, SubmissionTimeliness,
 * StudentProgressService). Kapag binago ang kuwenta sa server, baguhin din dito.
 */
export interface MetricDefinition {
  /** Pamagat ng card o chart */
  label: string;
  /** Ano ang ipinapakita (isang pangungusap) */
  shows: string;
  /** Eksaktong kuwenta, sa salita */
  formula: string;
  /** Sino o ano ang binibilang */
  includes: string;
  /** Ang hindi kasama */
  excludes?: string;
  /** Pinagkukunan ng datos at batayan ng oras */
  basis: string;
  /** semester = ang semester sa itaas ng page; analytics = saklaw at filter ng Analytics */
  scope: "semester" | "analytics";
  /** Kapag may kahawig na numero sa ibang lugar na sumasagot sa ibang tanong */
  alsoSee?: { id: string; why: string };
}

/** Karaniwang tuntunin: mga student mo lang, hindi naka-archive (ang revoked ay naka-archive) */
const YOUR_STUDENTS = "Your students in this semester.";
const NOT_ARCHIVED = "Archived students (including revoked accounts) and other coordinators' students.";
const ANALYTICS_STUDENTS = "Your students in the chosen scope (all time, a school year or a semester) and filters (section, company).";

/** Batch 13: saan galing ang required hours (training duration) */
const REQUIRED_FROM =
  "Required hours (training duration) come from the program of the student's coordinator, set by the director on Programs, " +
  "unless the coordinator set a custom value for that student. New students get the program's hours automatically.";

const OVERALL =
  "Overall progress is the same number students see on their Progress page: the average of the parts that have at least one item " +
  "(initial, pre- and post-deployment requirements: checked ÷ total; DTR: hours ÷ training duration, or months with hours ÷ DTR months " +
  "if there is no duration; weekly reports: rated ÷ total). Its DTR part counts DTRs not checked yet too.";

export const METRICS = {
  // ------------------------------------------------------------------ Dashboard: To do
  todoForChecking: {
    label: "Waiting for checking",
    shows: "Work your students turned in that you haven't checked yet. Opens Tracking filtered to it.",
    formula: "Requirement items (one per student and requirement) + weekly reports + DTRs with status For checking.",
    includes: YOUR_STUDENTS,
    excludes: `${NOT_ARCHIVED} Weekly report weeks and DTR months you archived.`,
    basis: "Live count from the current statuses.",
    scope: "semester",
  },
  todoRegistrations: {
    label: "Registrations to approve",
    shows: "People who registered with your link and wait for your approval.",
    formula: "Registrations with status Needs approval (and Awaiting verification when you verify registrations yourself).",
    includes: "Registrations for this semester made with your link.",
    basis: "Live count.",
    scope: "semester",
    alsoSee: { id: "registrationsByStatus", why: "the chart shows every registration status, this tile only the ones waiting for you" },
  },
  todoCompanyRequests: {
    label: "Company requests",
    shows: "Requests from students to add a company that are still pending.",
    formula: "Company requests with status Pending.",
    includes: "Requests for this semester sent to you.",
    basis: "Live count.",
    scope: "semester",
    alsoSee: { id: "companyRequests", why: "the chart shows every request status" },
  },
  todoApplications: {
    label: "Applications to accept",
    shows: "Student applications to a company department that wait for your answer.",
    formula: "Applications with status Pending.",
    includes: YOUR_STUDENTS,
    excludes: NOT_ARCHIVED,
    basis: "Live count.",
    scope: "semester",
    alsoSee: { id: "applications", why: "the chart shows every application status" },
  },

  // ------------------------------------------------------------------ Dashboard: main numbers
  totalStudents: {
    label: "Total students",
    shows: "How many students you have this semester. Every percentage on the Dashboard is out of this group.",
    formula: "Count of students.",
    includes: `${YOUR_STUDENTS} Any status.`,
    excludes: NOT_ARCHIVED,
    basis: "Live count.",
    scope: "semester",
  },
  partnerCompanies: {
    label: "Partner companies",
    shows: "Your host training establishments for this semester.",
    formula: "Count of companies.",
    includes: "Your companies in this semester, with or without students.",
    excludes: "Archived companies and company requests that aren't approved.",
    basis: "Live count.",
    scope: "semester",
  },
  departments: {
    label: "Departments",
    shows: "Departments under your partner companies.",
    formula: "Count of approved departments.",
    includes: "Approved departments of your partner companies.",
    excludes: "Archived or not yet approved departments.",
    basis: "Live count.",
    scope: "semester",
  },
  needsAttention: {
    label: "Needs attention",
    shows: `Students who have started but whose overall progress is below ${LOW_PROGRESS}%, lowest first, with their two weakest parts.`,
    formula: `Overall progress < ${LOW_PROGRESS}%. ${OVERALL}`,
    includes: "Students with status Deployed who have a company and department.",
    excludes: `For Approval, Approved and Completed students (new students at 0% would fill the list). ${NOT_ARCHIVED}`,
    basis: "Live, from the current requirements, DTRs and weekly reports.",
    scope: "semester",
  },
  notYetAssigned: {
    label: "Not yet assigned",
    shows: "Students who don't have a department (so no company) yet.",
    formula: "Students with no department.",
    includes: `${YOUR_STUDENTS} Any status. "Assigned" means having a department, even before being deployed.`,
    excludes: NOT_ARCHIVED,
    basis: "Live count.",
    scope: "semester",
  },
  inactive: {
    label: `Inactive (${INACTIVE_DAYS} days)`,
    shows: `Students with no activity in the last ${INACTIVE_DAYS} days, longest first. "No activity yet" means nothing was ever recorded.`,
    formula: `Last upload (file or link) or last saved DTR / weekly report draft is older than ${INACTIVE_DAYS} days, or there is none.`,
    includes: `${YOUR_STUDENTS} Any status except Completed.`,
    excludes: `Completed students. ${NOT_ARCHIVED}`,
    basis: "Upload and draft-save times.",
    scope: "semester",
  },
  almostDone: {
    label: "Almost done",
    shows: `Students with overall progress of ${HIGH_PROGRESS}% and above, highest first, with the hours they still need.`,
    formula: `Overall progress ≥ ${HIGH_PROGRESS}%. Hours left = training duration − hours from Checked DTRs (never below 0). ${OVERALL}`,
    includes: `${YOUR_STUDENTS} Any status.`,
    excludes: NOT_ARCHIVED,
    basis: `Live. Hours left use Checked DTRs only. ${REQUIRED_FROM}`,
    scope: "semester",
  },
  hoursRendered: {
    label: "Hours rendered",
    shows: "Hours your students rendered out of the hours they need, as a share.",
    formula:
      "Rendered = sum of each student's Checked DTR hours, counting each student only up to their own training duration. " +
      "Required = sum of training durations. Share = rendered ÷ required × 100, so it never goes over 100%.",
    includes: "Students with a training duration.",
    excludes: `Students without a training duration (listed under the bar). DTRs not checked yet. ${NOT_ARCHIVED}`,
    basis: `Checked DTRs only, the same hours as Analytics and the student's rendered hours. ${REQUIRED_FROM}`,
    scope: "semester",
    alsoSee: { id: "kpiHoursProgress", why: "Analytics averages each student's own share instead of adding up hours" },
  },
  averageProgress: {
    label: "Average progress",
    shows: "The average overall progress of your students.",
    formula: `Sum of each student's overall progress ÷ number of students. ${OVERALL}`,
    includes: `${YOUR_STUDENTS} Any status, so new students at 0% lower it.`,
    excludes: NOT_ARCHIVED,
    basis: "Live.",
    scope: "semester",
    alsoSee: { id: "progressDistribution", why: "the chart shows how the same progress is spread out" },
  },
  submissionsRequirements: {
    label: "Requirements: on time vs late",
    shows: "For every requirement you created, whether each student turned it in on time.",
    formula:
      "Per student and requirement. On time: turned in (For checking or Checked) and the last upload was on or before the due date. " +
      "Late: turned in after the due date. Missing: due date passed, not turned in. Not yet due: not turned in, due date still ahead.",
    includes: `${YOUR_STUDENTS} Post-deployment requirements only for Deployed or Completed students. Items without a due date count as on time once turned in.`,
    excludes: `Weekly reports. ${NOT_ARCHIVED}`,
    basis: "The student's last upload time vs the due date (the exact turn-in time isn't recorded).",
    scope: "semester",
    alsoSee: { id: "onTimeVsLate", why: "Analytics shows the same counts per requirement for any scope" },
  },
  submissionsDtr: {
    label: "DTR: on time vs late",
    shows: "For every DTR month you created, whether each student turned it in on time.",
    formula: "Same rules as requirements: on time, late, missing, not yet due, per student and DTR month.",
    includes: "Your Deployed or Completed students (others can't submit DTRs yet).",
    excludes: NOT_ARCHIVED,
    basis: "The student's last upload time vs the DTR month's due date.",
    scope: "semester",
    alsoSee: { id: "dtrStatusPerMonth", why: "that chart shows checking status, this one timing" },
  },
  mostMissing: {
    label: "Most missing",
    shows: "The three requirements or DTR months with the most missing submissions.",
    formula: "Count of students whose item is past due and not turned in, highest first.",
    includes: "The same items and students as the two on time vs late charts.",
    basis: "Last upload vs due date.",
    scope: "semester",
  },
  progressDistribution: {
    label: "Progress distribution",
    shows: "How many students fall in each overall progress range.",
    formula: `Students per range: ${PROGRESS_BUCKETS.join(", ")}. ${OVERALL}`,
    includes: `${YOUR_STUDENTS} Any status.`,
    excludes: NOT_ARCHIVED,
    basis: "Live.",
    scope: "semester",
  },
  studentStatus: {
    label: "Student status",
    shows: "Your students by their status on the Tracking page.",
    formula: "Count per status: For Approval, Approved, Deployed, Completed (empty status counts as For Approval).",
    includes: YOUR_STUDENTS,
    excludes: NOT_ARCHIVED,
    basis: "Live count.",
    scope: "semester",
    alsoSee: { id: "placementBySection", why: "Analytics shows the same split for all semesters, by section" },
  },

  // ------------------------------------------------------------------ Dashboard: activity this semester
  statusPerRequirement: {
    label: "Status per requirement",
    shows: "For each requirement, how many students are checked, waiting, need revision or haven't submitted.",
    formula: "Not submitted = expected students − checked − for checking − needs revision.",
    includes: "Expected: all your students for initial and pre-deployment requirements; only Deployed or Completed for post-deployment.",
    excludes: `Evaluations (they have their own chart). Archived requirements. ${NOT_ARCHIVED}`,
    basis: "Current status of each student's item, no due dates.",
    scope: "semester",
    alsoSee: { id: "submissionsRequirements", why: "that card is about timing, this one about checking status" },
  },
  uploadsByWeek: {
    label: "Uploads by week",
    shows: "Files and links your students uploaded each week, by kind of work. Darker = more.",
    formula: `Count of uploads per week (Monday to Sunday) and kind, for the last ${HEATMAP_WEEKS} weeks with uploads.`,
    includes: YOUR_STUDENTS,
    excludes: NOT_ARCHIVED,
    basis: "Upload time of each file or link.",
    scope: "semester",
  },
  hoursPerMonth: {
    label: "Hours rendered per month",
    shows: "Total DTR hours of your students for each DTR month.",
    formula: "Sum of hours of Checked DTRs per DTR month.",
    includes: YOUR_STUDENTS,
    excludes: `DTRs not checked yet. Archived DTR months. ${NOT_ARCHIVED}`,
    basis: "Checked DTRs only.",
    scope: "semester",
  },
  dtrStatusPerMonth: {
    label: "DTR status per month",
    shows: "For each DTR month, how many DTRs are checked, waiting, need revision or weren't submitted.",
    formula: "Not submitted = expected − checked − for checking − needs revision.",
    includes: "Expected = students who are Deployed or Completed now, for every month (DTR months have no year, so a student deployed later still counts for earlier months).",
    excludes: `Archived DTR months. ${NOT_ARCHIVED}`,
    basis: "Current DTR statuses.",
    scope: "semester",
  },
  weeklyPerWeek: {
    label: "Weekly reports per week",
    shows: "For each week, how many weekly reports are checked, waiting, need revision or weren't submitted. The line under the chart adds up all weeks.",
    formula: "Not submitted = expected − checked − for checking − needs revision.",
    includes: "Expected = Deployed or Completed students whose training started on or before the last day of that week (no start date = counted).",
    excludes: `Archived weeks. ${NOT_ARCHIVED}`,
    basis: "Current weekly report statuses and the students' training start dates.",
    scope: "semester",
  },
  evaluationStatus: {
    label: "Evaluation status",
    shows: "Midterm and final evaluations: checked, waiting, needing revision or not submitted.",
    formula: "Not submitted = expected − checked − for checking − needs revision.",
    includes: "Expected = students who are Deployed or Completed now.",
    excludes: NOT_ARCHIVED,
    basis: "Current evaluation statuses.",
    scope: "semester",
  },
  companyRequests: {
    label: "Company requests",
    shows: "Requests from students to add a company, by status.",
    formula: "Count of requests per status.",
    includes: "Requests for this semester sent to you.",
    basis: "Current request statuses.",
    scope: "semester",
  },
  applications: {
    label: "Applications",
    shows: "Student applications to company departments, by status.",
    formula: "Count of applications per status.",
    includes: YOUR_STUDENTS,
    excludes: NOT_ARCHIVED,
    basis: "Current application statuses.",
    scope: "semester",
  },
  registrationsByStatus: {
    label: "Registrations",
    shows: "Everyone who used your registration link this semester, by status, and how many got as far as an account.",
    formula:
      "Count per status. Under the chart: registered (all), email verified (verified or has an account), account created (has an account), verified by you.",
    includes: "Registrations for this semester made with your link.",
    excludes: "Unverified registrations older than 7 days (they are deleted automatically when email verification is used).",
    basis: "Current registration statuses.",
    scope: "semester",
  },
  registrationsOverTime: {
    label: "Registrations over time",
    shows: "New registrations per week.",
    formula: "Count of registrations by the week they were made (Monday to Sunday).",
    includes: "Registrations for this semester made with your link.",
    basis: "Registration time.",
    scope: "semester",
  },

  // ------------------------------------------------------------------ Analytics: KPIs
  kpiStudents: {
    label: "Students",
    shows: "Student records in the scope. A student in two semesters is two records; the line below says how many unique Student IDs.",
    formula: "Count of student records. Change = this semester − your previous semester (only for one semester without filters).",
    includes: `${ANALYTICS_STUDENTS} Any status.`,
    excludes: NOT_ARCHIVED,
    basis: "Current records.",
    scope: "analytics",
  },
  kpiPlacementRate: {
    label: "Placement rate",
    shows: "How many students who could be placed are placed.",
    formula: "Placement rate = students Deployed or Completed ÷ students Approved, Deployed or Completed × 100.",
    includes: ANALYTICS_STUDENTS,
    excludes: `For Approval students (not counted on either side). ${NOT_ARCHIVED}`,
    basis: "Current status.",
    scope: "analytics",
    alsoSee: { id: "trendPlacementCompletion", why: "the trend chart shows the same rate per semester" },
  },
  kpiCompletionRate: {
    label: "Completion rate",
    shows: "How many students completed their OJT.",
    formula: "Completion rate = students Completed ÷ all students × 100.",
    includes: `${ANALYTICS_STUDENTS} Any status.`,
    excludes: NOT_ARCHIVED,
    basis: "Current status.",
    scope: "analytics",
    alsoSee: { id: "trendPlacementCompletion", why: "the trend chart shows the same rate per semester" },
  },
  kpiHoursProgress: {
    label: "Hours progress",
    shows: "On average, how much of their required hours students have rendered.",
    formula: "Average over students of (rendered hours ÷ training duration), each capped at 100%.",
    includes: "Students in the scope who have a training duration.",
    excludes: `Students without a training duration (shown below the number). DTRs not checked yet. ${NOT_ARCHIVED}`,
    basis: `Checked DTRs only. ${REQUIRED_FROM}`,
    scope: "analytics",
    alsoSee: { id: "hoursRendered", why: "the Dashboard adds up hours instead of averaging each student's share" },
  },
  kpiRequirementsDone: {
    label: "Requirements done",
    shows: "How many expected requirement items are checked.",
    formula: "Checked items ÷ expected items × 100. Expected: every student for initial and pre-deployment, Deployed or Completed students for post-deployment.",
    includes: ANALYTICS_STUDENTS,
    excludes: `Evaluations, DTRs and weekly reports. Archived requirements. ${NOT_ARCHIVED}`,
    basis: "Current statuses.",
    scope: "analytics",
    alsoSee: { id: "trendHoursRequirements", why: "the trend chart shows the same share per semester" },
  },

  // ------------------------------------------------------------------ Analytics: trends
  trendStudents: {
    label: "Students per semester",
    shows: "Student records in each semester of the scope.",
    formula: "Count per semester.",
    includes: ANALYTICS_STUDENTS,
    excludes: NOT_ARCHIVED,
    basis: "Current records.",
    scope: "analytics",
  },
  trendPlacementCompletion: {
    label: "Placement and completion",
    shows: "Placement rate and completion rate for each semester.",
    formula: "Placement = Deployed or Completed ÷ Approved, Deployed or Completed × 100. Completion = Completed ÷ all students × 100.",
    includes: ANALYTICS_STUDENTS,
    excludes: NOT_ARCHIVED,
    basis: "Current status.",
    scope: "analytics",
  },
  trendHoursRequirements: {
    label: "Hours and requirements",
    shows: "Average hours progress and requirements done for each semester.",
    formula: "Same formulas as the Hours progress and Requirements done numbers, per semester.",
    includes: ANALYTICS_STUDENTS,
    excludes: NOT_ARCHIVED,
    basis: "Checked DTRs; current requirement statuses.",
    scope: "analytics",
  },
  trendEvaluationAverages: {
    label: "Evaluation averages",
    shows: "Average midterm and final evaluation score for each semester.",
    formula: "Average of normalized scores (out of 100) per semester and evaluation.",
    includes: "Evaluations of your students in the scope with a score above 0.",
    excludes: NOT_ARCHIVED,
    basis: "Saved evaluation scores.",
    scope: "analytics",
  },
  trendCompaniesRegistrations: {
    label: "Companies and registrations",
    shows: "For each semester: companies that have students, registrations made, and accounts created from them.",
    formula: "Companies = different companies of the students' current departments. Registrations = all with your link. Accounts = registrations that became a student account.",
    includes: ANALYTICS_STUDENTS,
    excludes: NOT_ARCHIVED,
    basis: "Current records.",
    scope: "analytics",
  },

  // ------------------------------------------------------------------ Analytics: students
  placementBySection: {
    label: "Placement status by section",
    shows: "Where students are in the OJT process, for all sections together (first bar) and for each section.",
    formula: "Count per status and section. The bar length is the number of students in the section.",
    includes: `${ANALYTICS_STUDENTS} Any status.`,
    excludes: NOT_ARCHIVED,
    basis: "Current status.",
    scope: "analytics",
  },
  studentsBySex: {
    label: "Students by sex",
    shows: "Sex at birth, as recorded in the student profile.",
    formula: "Count per value; empty = Not set.",
    includes: ANALYTICS_STUDENTS,
    excludes: NOT_ARCHIVED,
    basis: "Student profile.",
    scope: "analytics",
  },
  studentsByYear: {
    label: "Students by year level",
    shows: "Year level from the student profile.",
    formula: "Count per value; empty = Not set.",
    includes: ANALYTICS_STUDENTS,
    excludes: NOT_ARCHIVED,
    basis: "Student profile.",
    scope: "analytics",
  },

  // ------------------------------------------------------------------ Analytics: requirements, hours, evaluations, companies
  onTimeVsLate: {
    label: "On time vs late",
    shows: "Turn-in timing for each requirement. Requirements with the same title in several semesters are added together.",
    formula: "Same rules as the Dashboard: on time, late, missing, not yet due, per student and requirement.",
    includes: `${ANALYTICS_STUDENTS} Post-deployment requirements only for Deployed or Completed students.`,
    excludes: `Evaluations and weekly reports. ${NOT_ARCHIVED}`,
    basis: "Last upload time vs the due date.",
    scope: "analytics",
  },
  hoursBuckets: {
    label: "Hours progress",
    shows: "How many students are in each range of rendered ÷ required hours.",
    formula: `Students per range: ${HOURS_BUCKETS.join(", ")}.`,
    includes: `${ANALYTICS_STUDENTS} Students without a training duration are in "No required hours".`,
    excludes: `DTRs not checked yet. ${NOT_ARCHIVED}`,
    basis: `Checked DTRs only. ${REQUIRED_FROM}`,
    scope: "analytics",
  },
  avgHoursBySection: {
    label: "Average hours by section",
    shows: "Average rendered hours and average required hours in each section.",
    formula: "Rendered = average of rendered hours of all students in the section. Required = average training duration of students who have one.",
    includes: ANALYTICS_STUDENTS,
    excludes: `DTRs not checked yet. ${NOT_ARCHIVED}`,
    basis: `Checked DTRs only. Note: rendered includes students without a training duration, required doesn't. ${REQUIRED_FROM}`,
    scope: "analytics",
  },
  supervisorRatings: {
    label: "Supervisor ratings",
    shows: "Ratings supervisors gave on weekly reports (1 to 5).",
    formula: "Count of weekly reports per rating.",
    includes: "Weekly reports of your students in the scope that have a rating.",
    excludes: NOT_ARCHIVED,
    basis: "Saved ratings.",
    scope: "analytics",
  },
  scoreRanges: {
    label: "Midterm vs final scores",
    shows: "Number of evaluations per score range (out of 100).",
    formula: `Count per range: ${SCORE_BUCKETS.join(", ")}.`,
    includes: "Evaluations of your students in the scope with a score above 0.",
    excludes: NOT_ARCHIVED,
    basis: "Saved evaluation scores (normalized to 100).",
    scope: "analytics",
  },
  criteriaMidterm: {
    label: "Midterm: average per criterion",
    shows: "Average rating per criterion of the midterm evaluation.",
    formula: "Average score ÷ the criterion's highest score × 100.",
    includes: "Midterm evaluations of your students in the scope.",
    excludes: NOT_ARCHIVED,
    basis: "Saved evaluation scores.",
    scope: "analytics",
  },
  criteriaFinal: {
    label: "Final: average per criterion",
    shows: "Average grade per criterion of the final evaluation.",
    formula: "Average score ÷ the criterion's highest score × 100.",
    includes: "Final evaluations of your students in the scope.",
    excludes: NOT_ARCHIVED,
    basis: "Saved evaluation scores.",
    scope: "analytics",
  },
  studentsPerCompany: {
    label: "Students per company",
    shows: `Top ${TOP_COMPANIES} host training establishments by deployed students; the rest are added up as "Other companies".`,
    formula: "Count of Deployed or Completed students per company (a company in several semesters counts once, by name).",
    includes: `${ANALYTICS_STUDENTS} The same rule as the Deployed number on Companies.`,
    excludes: `Students assigned but not deployed yet. Students without a company (shown below the chart). ${NOT_ARCHIVED}`,
    basis: "Each student's current company.",
    scope: "analytics",
  },
  companiesByNature: {
    label: "Companies by nature",
    shows: "Your approved companies by nature of business.",
    formula: "Count of different company names per nature.",
    includes: "Your approved companies in the scope.",
    excludes: "Archived companies and requests that aren't approved.",
    basis: "Company records.",
    scope: "analytics",
  },
  topSkills: {
    label: "Top skills",
    shows: "Skills your students listed most often.",
    formula: "Students per skill, top 10.",
    includes: ANALYTICS_STUDENTS,
    excludes: NOT_ARCHIVED,
    basis: "Student skills.",
    scope: "analytics",
  },
  predictedEmployability: {
    label: "Predicted employability",
    shows: "Students per predicted employability level, where a prediction exists.",
    formula: "Count per level.",
    includes: "Students in the scope who have a prediction.",
    excludes: NOT_ARCHIVED,
    basis: "Employability prediction (model output).",
    scope: "analytics",
  },
} as const satisfies Record<string, MetricDefinition>;

export type MetricId = keyof typeof METRICS;

export function metric(id: MetricId): MetricDefinition {
  return METRICS[id];
}
