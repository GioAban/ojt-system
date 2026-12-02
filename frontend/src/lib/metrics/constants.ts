/**
 * Mga hangganan na ginagamit ng server sa pagkuwenta. Dapat pareho ng nasa backend
 * (CoordinatorDashboardController, AnalyticsService); sinusuri ito ng definitions.test.ts.
 */
export const LOW_PROGRESS = 40;
export const HIGH_PROGRESS = 80;
export const INACTIVE_DAYS = 7;
/** Pinakamaraming pangalan sa listahan ng walang training duration */
export const LIST_LIMIT = 10;
export const TOP_COMPANIES = 10;
export const HEATMAP_WEEKS = 20;
/** Overall progress (Dashboard) */
export const PROGRESS_BUCKETS = ["0–25%", "26–50%", "51–75%", "76–100%"] as const;
/** Hours progress (Analytics) */
export const HOURS_BUCKETS = ["0-24%", "25-49%", "50-74%", "75-99%", "100%", "No required hours"] as const;
export const SCORE_BUCKETS = ["Below 75", "75-79", "80-84", "85-89", "90-94", "95-100"] as const;
