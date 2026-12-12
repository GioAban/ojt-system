// Pag-download bilang Excel (.xlsx) sa browser: kung ano ang nasa screen (mga napiling column, filter, ayos at edit).
// Hiwalay na chunk ang ExcelJS: nilo-load lang kapag pinindot ang Download Excel.

import { signatoryRows, type ManualSignatory, type SignAlign } from "@/lib/manualSignatories";
import { annualColumns } from "@/lib/annualReport";
import { hteColumnsOf, resolveTitle } from "@/lib/hteCells";
import { cellOf, orderedColumns, visibleUnits } from "@/lib/listTemplates";
import { listFilterLine } from "@/lib/reportFilterLine";
import type { LiveStudents } from "@/lib/reportStudentFilters";
import { EXCEL_DATE_FORMAT, blankText, displayOf, formatDates } from "@/lib/reportDisplay";
import { FOOTER_ASPECT, FOOTER_SRC, paperInches } from "@/lib/reportFooter";
import { isJpeg, withFooterPicture, type FooterPicture } from "@/lib/xlsxFooter";
import type {
  AnnualContent, DateFormat, DisplaySettings, HteContent, HteVariant, ListContent, PageSettings, ReportContext,
} from "@/types/reports";

export type ExcelKind = "text" | "number" | "date";

export interface ExcelColumn {
  label: string;
  kind?: ExcelKind;
}

export type ExcelRow = { group: string } | { cells: string[] };

export interface ExcelTable {
  heading?: string;
  columns: ExcelColumn[];
  rows: ExcelRow[];
}

export interface ExcelDocument {
  title: string;
  context: ReportContext;
  tables: ExcelTable[];
  /** Pirmahan sa ibaba (pagkatapos ng isang blangkong row); wala = walang pirmahan */
  signatories?: ManualSignatory[];
  /** Mula sa sidebar: subtitle sa ilalim ng pamagat, teksto bago at pagkatapos ng mga table */
  subtitle?: string;
  headerText?: string;
  footerText?: string;
  /** Format ng mga petsa sa Excel (nananatiling tunay na petsa) */
  dateFormat?: DateFormat;
  /** Batch 20: papel at oryentasyon ng report (para sa print ng Excel at sa footer) */
  page?: Pick<PageSettings, "orientation" | "paper">;
  /** Mga filter na naka-on, isang linya ("Filters: ..." pagkatapos ng Semester); wala = walang filter */
  filterLine?: string;
}

/**
 * Batch 20: sa pagsubok (Excel 365 sa Windows, Export to PDF), mas malaki nang ~16/15 ang larawan sa header/footer
 * kaysa sa sukat na nakasulat (kahit iyon ang sinasabi ng Excel). Kaya pinaliliit ito nang ganoon: lalabas nang
 * eksakto sa pagitan ng mga margin; kung walang ganitong paglaki, bahagyang mas makitid lang (hindi kailanman lalampas).
 */
export const EXCEL_HF_GROWTH = 16 / 15;

/**
 * Batch 20: pinakamalapad na papel na tiyak na kasya ang larawan kahit walang Long bond (Folio) ang printer: sa
 * pagsubok, Letter ang ginamit ng Excel sa Long bond, kaya naputol ang 12 in na larawan sa landscape.
 * Letter at A4, ang mas makitid (pulgada).
 */
export const EXCEL_SAFE_WIDTH = { portrait: 210 / 25.4, landscape: 11 } as const;

/** Batch 20: mga margin ng Excel (pulgada) at ang sukat ng larawan sa footer, mula sa papel ng report */
export function excelPageLayout(page: Pick<PageSettings, "orientation" | "paper">) {
  const { width } = paperInches(page);
  const side = 0.5;
  const footer = 0.3;
  // Kasya sa papel ng report, at sa Letter/A4 kung doon ito ipi-print (nakagitna; hindi kailanman naputol)
  const printedWidth = Math.min(width, EXCEL_SAFE_WIDTH[page.orientation]) - 2 * side;
  const printedHeight = printedWidth / FOOTER_ASPECT;
  return {
    // Sa itaas ng larawan: ang "Page N of M" (~0.25 in) at puwang bago ang laman
    margins: { left: side, right: side, top: 0.75, bottom: +(footer + printedHeight + 0.25 + 0.15).toFixed(2), header: 0.3, footer },
    picture: { widthPt: (printedWidth * 72) / EXCEL_HF_GROWTH, heightPt: (printedHeight * 72) / EXCEL_HF_GROWTH },
    /** Excel: 9 = A4, 14 = Folio (8.5 x 13 in, ang long bond) */
    paperSize: page.paper === "a4" ? 9 : 14,
  };
}

const MONTHS = ["january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december"];

/** "August 1, 2025" o "2025-08-01" -> petsa sa UTC (para hindi umusog ng isang araw); null kung hindi petsa */
export function parseDate(raw: string): Date | null {
  const s = raw.trim();
  let m = /^(\d{4})-(\d{1,2})-(\d{1,2})$/.exec(s);
  if (m) return new Date(Date.UTC(+m[1], +m[2] - 1, +m[3]));
  m = /^([A-Za-z]+)\s+(\d{1,2}),\s*(\d{4})$/.exec(s);
  if (!m) return null;
  const month = MONTHS.indexOf(m[1].toLowerCase());
  return month < 0 ? null : new Date(Date.UTC(+m[3], month, +m[2]));
}

/** Numero kung numero talaga; kung binago ng coordinator at naging teksto, teksto pa rin */
export function excelValue(raw: string, kind: ExcelKind = "text"): string | number | Date {
  if (kind === "number") {
    const s = raw.trim();
    if (s !== "" && /^-?\d+(\.\d+)?$/.test(s)) return Number(s);
  }
  if (kind === "date") {
    const d = parseDate(raw);
    if (d) return d;
  }
  return raw;
}

const FORBIDDEN_FILE = /[\\/:*?"<>|]+/g;

export function excelFileName(title: string, semester: string) {
  const name = [title.trim() || "Report", semester.trim()].filter(Boolean).join(" - ");
  return `${name.replace(FORBIDDEN_FILE, " ").replace(/\s+/g, " ").trim()}.xlsx`;
}

const sheetName = (title: string) => (title.replace(/[\\/:*?"'[\]]+/g, " ").trim() || "Report").slice(0, 31);

const MIN_WIDTH = 8;
const MAX_WIDTH = 45;

type ExcelJsModule = typeof import("exceljs");

/** Binubuo ang .xlsx (walang larawan sa footer pa); hiwalay para masubukan sa Node */
export async function buildExcel(doc: ExcelDocument, ExcelJS: ExcelJsModule): Promise<Uint8Array> {
  const book = new ExcelJS.Workbook();
  const ws = book.addWorksheet(sheetName(doc.title));
  const ctx = doc.context;

  const headerLines = [
    ["", doc.title],
    ["College", ctx.collegeName],
    ["Program", ctx.programName],
    ["Semester", ctx.semesterName],
    // Mga filter na naka-on (wala kapag walang filter: pareho sa dati)
    ["Filters", doc.filterLine],
    ["Date generated", new Date().toLocaleDateString(undefined, { dateStyle: "long" })],
  ] as const;
  for (const [label, value] of headerLines) {
    if (!value) continue;
    const row = ws.addRow([label ? `${label}: ${value}` : value]);
    if (!label) row.font = { bold: true, size: 14 };
    if (!label && doc.subtitle?.trim()) ws.addRow([doc.subtitle.trim()]).font = { italic: true };
  }
  if (doc.headerText?.trim()) {
    ws.addRow([]);
    ws.addRow([doc.headerText.trim()]).alignment = { wrapText: true, vertical: "top" };
  }
  const dateFormat = EXCEL_DATE_FORMAT[doc.dateFormat ?? "long"];

  const widths: number[] = [];
  const grow = (i: number, text: string) => {
    const longest = text.split("\n").reduce((n, l) => Math.max(n, l.length), 0);
    widths[i] = Math.min(MAX_WIDTH, Math.max(widths[i] ?? MIN_WIDTH, longest + 2));
  };

  let firstHeaderRow = 0;
  for (const table of doc.tables) {
    ws.addRow([]);
    if (table.heading) ws.addRow([table.heading]).font = { bold: true };

    const header = ws.addRow(table.columns.map((c) => c.label));
    if (!firstHeaderRow) firstHeaderRow = header.number;
    header.font = { bold: true };
    header.alignment = { wrapText: true, vertical: "middle", horizontal: "center" };
    header.eachCell((cell) => {
      cell.fill = { type: "pattern", pattern: "solid", fgColor: { argb: "FFE7E6E6" } };
      cell.border = { bottom: { style: "thin" } };
    });
    table.columns.forEach((c, i) => grow(i, c.label));

    for (const r of table.rows) {
      if ("group" in r) {
        const row = ws.addRow([r.group]);
        row.font = { bold: true };
        ws.mergeCells(row.number, 1, row.number, table.columns.length);
        row.getCell(1).fill = { type: "pattern", pattern: "solid", fgColor: { argb: "FFF3F3F3" } };
        continue;
      }
      const row = ws.addRow(r.cells.map((value, i) => excelValue(value, table.columns[i]?.kind)));
      row.alignment = { wrapText: true, vertical: "top" };
      r.cells.forEach((value, i) => {
        grow(i, value);
        if (row.getCell(i + 1).value instanceof Date) row.getCell(i + 1).numFmt = dateFormat;
      });
    }
  }
  if (doc.footerText?.trim()) {
    ws.addRow([]);
    ws.addRow([doc.footerText.trim()]).alignment = { wrapText: true, vertical: "top" };
  }

  // Pirmahan: kaliwa sa unang column, gitna sa gitnang column, kanan sa huling column ng table
  const signers = doc.signatories ?? [];
  if (signers.length > 0) {
    const span = Math.max(3, ...doc.tables.map((t) => t.columns.length));
    const col: Record<SignAlign, number> = { left: 1, center: Math.ceil(span / 2), right: span };
    const horizontal: Record<SignAlign, "left" | "center" | "right"> = { left: "left", center: "center", right: "right" };
    ws.addRow([]);
    for (const group of signatoryRows(signers)) {
      ws.addRow([]);
      const lines: { text: (s: ManualSignatory) => string; bold?: boolean }[] = [
        ...(group.some((s) => s.label.trim()) ? [{ text: (s: ManualSignatory) => s.label }] : []),
        { text: () => "" },
        { text: (s) => s.name.toUpperCase(), bold: true },
        { text: (s) => s.position },
        ...(group.some((s) => s.dateLine) ? [{ text: (s: ManualSignatory) => (s.dateLine ? "Date: ______________" : "") }] : []),
      ];
      for (const line of lines) {
        const row = ws.addRow([]);
        for (const s of group) {
          const cell = row.getCell(col[s.align]);
          cell.value = line.text(s);
          cell.alignment = { horizontal: horizontal[s.align], wrapText: true };
          if (line.bold) cell.font = { bold: true };
          grow(col[s.align] - 1, line.text(s));
        }
      }
    }
  }

  widths.forEach((w, i) => { ws.getColumn(i + 1).width = w; });

  // Isang table lang ang may saysay na i-freeze ang header (ang Annual Report ay may dalawa)
  if (doc.tables.length === 1 && firstHeaderRow) {
    ws.views = [{ state: "frozen", ySplit: firstHeaderRow }];
  }

  // Batch 20: papel at oryentasyon ng report, kasya sa lapad, at "Page N of M" sa footer (ang larawan ay idinadagdag pagkatapos)
  const layout = excelPageLayout(doc.page ?? { orientation: "landscape", paper: "long" });
  ws.pageSetup = {
    ...ws.pageSetup,
    paperSize: layout.paperSize as never,
    orientation: doc.page?.orientation ?? "landscape",
    fitToPage: true,
    fitToWidth: 1,
    fitToHeight: 0,
    margins: layout.margins,
  };
  ws.headerFooter = { oddFooter: "&CPage &P of &N" };

  return new Uint8Array(await book.xlsx.writeBuffer());
}

/** Ang JPEG ng footer (pang-print; kapag wala, ang pang-screen); null kapag hindi makuha */
async function footerJpeg(): Promise<Uint8Array | null> {
  for (const src of [FOOTER_SRC.print, FOOTER_SRC.screen]) {
    try {
      const res = await fetch(src);
      if (!res.ok) continue;
      const bytes = new Uint8Array(await res.arrayBuffer());
      if (isJpeg(bytes)) return bytes;
    } catch {
      // subukan ang susunod
    }
  }
  return null;
}

/** Ang .xlsx na may larawan sa footer kung kaya; kung hindi, wala nito (hindi kailanman sirang file) */
export async function excelWithFooter(doc: ExcelDocument, ExcelJS: ExcelJsModule, jpeg: Uint8Array | null) {
  const base = await buildExcel(doc, ExcelJS);
  const layout = excelPageLayout(doc.page ?? { orientation: "landscape", paper: "long" });
  const picture: FooterPicture | null = jpeg ? { jpeg, ...layout.picture } : null;
  // Tseke: dapat mabasa ulit ng ExcelJS ang bagong file
  return withFooterPicture(base, picture, async (data) => {
    await new ExcelJS.Workbook().xlsx.load(data.slice().buffer as ArrayBuffer);
  });
}

export async function downloadExcel(doc: ExcelDocument) {
  const [{ default: ExcelJS }, jpeg] = await Promise.all([import("exceljs"), footerJpeg()]);
  const { data } = await excelWithFooter(doc, ExcelJS as unknown as ExcelJsModule, jpeg);
  const ctx = doc.context;
  const url = URL.createObjectURL(new Blob([data.slice().buffer as ArrayBuffer], {
    type: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
  }));
  const a = document.createElement("a");
  a.href = url;
  a.download = excelFileName(doc.title, ctx.semesterName);
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}

// ---- Laman bawat uri ng report ---------------------------------------------

/** Blangkong cell ayon sa Advanced (ang petsa ay nananatiling petsa para sa Excel) */
const filled = (value: string, display: DisplaySettings) => (value.trim() ? value : blankText(display.blank));

/** @param live ang mga student ng semester (para sa filter ng Subject code at Sex at birth) */
export function listExcel(c: ListContent, title: string, context: ReportContext, live?: LiveStudents): ExcelDocument {
  const columns = orderedColumns(c);
  // Mga filter na naka-on; wala sa dokumento kapag walang filter (pareho sa dati)
  const filterLine = listFilterLine(c);
  const display = displayOf(c.display);
  const rows: ExcelRow[] = visibleUnits(c, live).map((u) => (u.kind === "group"
    ? { group: `${u.label} (${u.count})` }
    : {
        cells: [
          ...(display.rowNumbers ? [String(u.number)] : []),
          ...columns.map((col) => filled(cellOf(c, u.row, col.key), display)),
        ],
      }));
  return {
    title,
    context,
    subtitle: c.subtitle,
    headerText: c.headerText,
    footerText: c.footerText,
    dateFormat: display.dateFormat,
    page: c.settings,
    ...(filterLine ? { filterLine } : {}),
    tables: [{
      columns: [
        ...(display.rowNumbers ? [{ label: "NO.", kind: "number" as const }] : []),
        ...columns.map((col) => ({ label: col.label, kind: col.kind })),
      ],
      rows,
    }],
  };
}

/**
 * @param filterLine mga filter na naka-on (hteFilterLine, kailangan ang datos ng system para sa pangalan ng company);
 *   wala o "" = walang linya ng filter (pareho sa dati)
 */
export function hteExcel(c: HteContent, title: string, context: ReportContext, variant: HteVariant, filterLine?: string): ExcelDocument {
  const cols = hteColumnsOf(c);
  const display = displayOf(c.display);
  const showBullets = !cols.includes("department");
  const rows: ExcelRow[] = [];
  let n = 0;
  for (const g of c.groups) {
    // Inuulit ang company sa bawat row para gumana ang sort at filter sa Excel
    const company = g.noHte ? "" : [g.name, ...(showBullets ? g.departments.filter(Boolean).map((d) => `• ${d}`) : [])].join("\n");
    for (const s of g.students) {
      n++;
      const cells: string[] = [];
      for (const col of cols) {
        if (col === "company") cells.push(company);
        else if (col === "name") cells.push(s.name);
        else if (col === "program") cells.push(s.program);
        else if (col === "gender") cells.push(s.gender);
        else if (col === "period") cells.push(variant === "report" ? formatDates(s.period, display.dateFormat) : "");
        else if (col === "department") cells.push(s.department ?? "");
      }
      rows.push({ cells: [...(display.rowNumbers ? [String(n)] : []), ...cells.map((v) => filled(v, display))] });
    }
  }
  const LABELS: Record<string, string> = {
    company: "HOST TRAINING ESTABLISHMENT", name: "NAME OF STUDENT", program: "PROGRAM", gender: "SEX AT BIRTH",
    period: "PERIOD OF TRAINING", department: "DEPARTMENT",
  };
  return {
    title: title || resolveTitle(c, variant, context).lines.join(" "),
    context,
    subtitle: c.subtitle,
    headerText: c.headerText,
    footerText: c.footerText,
    dateFormat: display.dateFormat,
    page: c.settings,
    ...(filterLine ? { filterLine } : {}),
    tables: [{
      columns: [...(display.rowNumbers ? [{ label: "NO.", kind: "number" as const }] : []), ...cols.map((k) => ({ label: LABELS[k] }))],
      rows,
    }],
  };
}

export function annualExcel(c: AnnualContent, title: string, context: ReportContext): ExcelDocument {
  const { issues } = annualColumns(c);
  const display = displayOf(c.display);
  return {
    title,
    context,
    subtitle: c.subtitle,
    headerText: c.headerText,
    footerText: c.footerText,
    dateFormat: display.dateFormat,
    page: c.settings,
    tables: [
      {
        heading: "ISSUES AND CONCERNS, SOLUTIONS AND RECOMMENDATIONS",
        columns: issues.map((col) => ({ label: col.label })),
        rows: c.issues.map((r) => ({ cells: issues.map((col) => filled(r[col.key], display)) })),
      },
    ],
  };
}
