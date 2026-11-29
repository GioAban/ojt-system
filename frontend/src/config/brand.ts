export const brand = {
  university: "Urdaneta City University",
  shortName: "UCU",
  location: "Urdaneta City, Pangasinan, Philippines",
  systemName: "OJT SYSTEM",
  systemDescription:
    "Monitoring, documentation, and evaluation of student on-the-job training.",
} as const;

/**
 * Beta notice: ang "Beta" badge sa tabi ng pangalan ng system (sidebar) at ang maikling linya sa login page.
 * Gawing false ang enabled para mawala ang lahat; walang ibang kailangang galawin.
 */
export const BETA = {
  enabled: true,
  label: "Beta",
  loginNote: "Beta: this system is still being tested. Please report any problems to your coordinator.",
} as const;
