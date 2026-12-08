// Mga type ng psgc-core.mjs (para sa mga test sa src/)
export interface RawRow { code: unknown; name: unknown; level: unknown; corr?: unknown; superscript?: string }
export interface IndexFile {
  version: string;
  source: string;
  provinces: { code: string; name: string; cities: { code: string; name: string }[] }[];
}
export interface ProvinceFile { version: string; province: string; cities: Record<string, [string, string][]> }
export interface BackendFile {
  version: string;
  source: string;
  provinces: { code: string; name: string; cities: { code: string; name: string; barangays: [string, string][] }[] }[];
}
export const METRO_MANILA: { code: string; name: string };
export const HUC_PROVINCE: Record<string, string>;
export function hucKey(name: string): string;
export const FOOTNOTE_MARKS: Record<string, { mark: string; reason: string }>;
export const ASTERISK_MARKS: Record<string, string>;
export const SPECIAL_GEOGRAPHIC_AREA: { code: string; fileName: string; name: string };
export const NO_LEVEL_ROWS: Record<string, { fileName: string; use: "skip" | "province" }>;
export const HUC_CORR_EXCEPTIONS: Record<string, string>;
export function cleanName(code: string, rawName: unknown, superscript: string | undefined, problems: string[], applied?: string[]): string;
export function cellText(value: unknown): string | { text: string; superscript: string };
export function levelOf(raw: unknown): string | null;
export function code10(raw: unknown): string | null;
export function buildPsgc(rows: RawRow[], meta: { version: string; source?: string }): {
  index: IndexFile;
  provinceFiles: Record<string, ProvinceFile>;
  backend: BackendFile;
  problems: string[];
  applied: string[];
  regions: number;
};
export function parseCsv(text: string): string[][];
export function rowsFromTable(table: (string | { text: string; superscript: string })[][]): RawRow[];
