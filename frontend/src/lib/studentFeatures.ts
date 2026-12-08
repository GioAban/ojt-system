/** Mga online editor na puwedeng patayin ng coordinator sa Settings (GET /student/features) */
export interface StudentFeatures {
  weeklyEditor: boolean;
  dtrMaker: boolean;
  evalEncoding: boolean;
  /** Batch 30: puwedeng bawiin ang naipasa (false kapag "Don't allow students to unsubmit") */
  unsubmit: boolean;
}

/** Gaya ng dati: naka-on lahat */
export const ALL_FEATURES_ON: StudentFeatures = { weeklyEditor: true, dtrMaker: true, evalEncoding: true, unsubmit: true };
