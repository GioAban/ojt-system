/** Mga online editor na puwedeng patayin ng coordinator sa Settings (GET /student/features) */
export interface StudentFeatures {
  weeklyEditor: boolean;
  dtrMaker: boolean;
  evalEncoding: boolean;
}

/** Gaya ng dati: naka-on lahat */
export const ALL_FEATURES_ON: StudentFeatures = { weeklyEditor: true, dtrMaker: true, evalEncoding: true };
