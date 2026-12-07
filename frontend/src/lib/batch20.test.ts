/// <reference types="node" />
import { readFileSync, readdirSync, existsSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import ExcelJS from "exceljs";
import { strFromU8, unzipSync } from "fflate";
import { describe, expect, it } from "vitest";
import { MARGINS, PAPERS } from "@/lib/paperExport";
import {
  BODY_GAP, FOOTER_ALT, FOOTER_ASPECT, FOOTER_EDGE, FOOTER_SOURCE, FOOTER_SRC, NUMBER_GAP, NUMBER_HEIGHT, footerBox, paperInches,
} from "@/lib/reportFooter";
import { ReportFooter } from "@/components/reports/ReportFooter";
import { REPORT_TYPES } from "@/lib/reportCatalog";
import { EXCEL_HF_GROWTH, EXCEL_SAFE_WIDTH, buildExcel, excelPageLayout, excelWithFooter, type ExcelDocument } from "@/lib/reportExcel";
import { addFooterPictureParts, withFooterPicture } from "@/lib/xlsxFooter";
import type { Margins, Orientation, PaperKind } from "@/types/reports";

/** Batch 20: ang footer ng unibersidad sa bawat pahina ng mga report ng coordinator. Gawa-gawang datos lang. */
const ROOT = fileURLToPath(new URL("../..", import.meta.url));
const PUBLIC = join(ROOT, "public", "logos");

function jpegInfo(file: string) {
  const b = readFileSync(file);
  expect([b[0], b[1], b[2]]).toEqual([0xff, 0xd8, 0xff]);
  let i = 2;
  while (i < b.length) {
    if (b[i] !== 0xff) { i++; continue; }
    const m = b[i + 1];
    const len = b.readUInt16BE(i + 2);
    if (m >= 0xc0 && m <= 0xcf && ![0xc4, 0xc8, 0xcc].includes(m)) {
      return { baseline: m === 0xc0, height: b.readUInt16BE(i + 5), width: b.readUInt16BE(i + 7), bytes: b.length };
    }
    i += 2 + len;
  }
  throw new Error(`no SOF in ${file}`);
}

const PAPER_KINDS: PaperKind[] = ["long", "a4"];
const ORIENTATIONS: Orientation[] = ["portrait", "landscape"];
const MARGIN_KINDS: Margins[] = ["narrow", "normal", "wide"];

describe("Batch 20: footer images", () => {
  it("ships only the two small copies; the 8000 px original stays in assets-src", () => {
    const original = jpegInfo(join(ROOT, "assets-src", "report-footer.jpg"));
    expect([original.width, original.height]).toEqual([FOOTER_SOURCE.width, FOOTER_SOURCE.height]);
    expect(existsSync(join(PUBLIC, "report-footer.jpg"))).toBe(false);
    expect(readdirSync(PUBLIC).filter((f: string) => f.startsWith("report-footer")).sort())
      .toEqual(["report-footer-print.jpg", "report-footer-screen.jpg"]);

    const screen = jpegInfo(join(ROOT, "public", FOOTER_SRC.screen));
    const print = jpegInfo(join(ROOT, "public", FOOTER_SRC.print));
    expect(screen.width).toBeGreaterThanOrEqual(1600);
    expect(screen.width).toBeLessThanOrEqual(2000);
    expect(print.width).toBeGreaterThanOrEqual(3000);
    for (const c of [screen, print]) {
      expect(c.baseline).toBe(true);
      expect(Math.abs(c.width / c.height - FOOTER_ASPECT) / FOOTER_ASPECT).toBeLessThan(0.005);
    }
    expect(screen.bytes).toBeLessThan(80_000);
    expect(print.bytes).toBeLessThan(160_000);
  });
});

describe("Batch 20: footer geometry", () => {
  it("spans the printable width, keeps the aspect ratio and never sits under the content", () => {
    for (const paper of PAPER_KINDS) for (const orientation of ORIENTATIONS) for (const margins of MARGIN_KINDS) {
      for (const pageNumbers of [true, false]) {
        const label = `${paper} ${orientation} ${margins} ${pageNumbers}`;
        const b = footerBox({ paper, orientation, margins, pageNumbers });
        const m = MARGINS[margins];
        const p = PAPERS[paper];
        expect(b.pageWidth, label).toBe(orientation === "portrait" ? p.short : p.long);
        expect(b.left, label).toBe(m.left);
        expect(b.width, label).toBe(b.pageWidth - m.left - m.right);
        expect(Math.abs(b.height - b.width / FOOTER_ASPECT), label).toBeLessThan(0.5);
        expect(b.pageHeight - (b.top + b.height), label).toBe(FOOTER_EDGE);
        if (pageNumbers) expect(b.numberTop, label).toBe(b.top - NUMBER_GAP - NUMBER_HEIGHT);
        else expect(b.numberTop, label).toBeNull();
        const highest = b.numberTop ?? b.top;
        // Ang laman ay natatapos sa itaas ng numero at ng larawan, may puwang
        expect(b.pageHeight - b.bottomMargin, label).toBeLessThanOrEqual(highest - BODY_GAP);
        // Lumalaki lang ang margin kapag kailangan
        expect(b.bottomMargin, label).toBe(Math.max(m.bottom, b.pageHeight - highest + BODY_GAP));
        // Ang kailangan ng footer (hindi ang napiling margin) ay maliit na bahagi ng pahina
        expect((b.pageHeight - highest + BODY_GAP) / b.pageHeight, label).toBeLessThan(0.15);
      }
    }
  });

  it("keeps the 1 in margin on long bond portrait and grows it for narrow margins and landscape", () => {
    expect(footerBox({ paper: "long", orientation: "portrait", margins: "normal", pageNumbers: true }).bottomMargin).toBe(96);
    expect(footerBox({ paper: "long", orientation: "portrait", margins: "narrow", pageNumbers: true }).bottomMargin).toBeGreaterThan(48);
    expect(footerBox({ paper: "long", orientation: "landscape", margins: "normal", pageNumbers: true }).bottomMargin).toBeGreaterThan(96);
  });
});

describe("Batch 20: footer component", () => {
  it("renders one real <img> footer, with the page number above it", () => {
    const box = footerBox({ paper: "long", orientation: "portrait", margins: "normal", pageNumbers: true });
    for (const print of [false, true]) {
      const html = renderToStaticMarkup(createElement(ReportFooter, { box, print, pageNumber: 2, pageCount: 3 }));
      expect(html.match(/<img /g)).toHaveLength(1);
      expect(html).toContain(`src="${print ? FOOTER_SRC.print : FOOTER_SRC.screen}"`);
      expect(html).toContain(`alt="${FOOTER_ALT}"`);
      expect(html).toContain(`width="${Math.round(box.width)}"`);
      expect(html).toContain("data-report-footer");
      // Sa PDF, idinidikit ng jsPDF ang footer (hindi kinukunan ng html2canvas)
      expect(html.includes('data-html2canvas-ignore="true"')).toBe(print);
      expect(html).toContain("Page 2 of 3");
      expect(html).not.toMatch(/background-image/);
    }
    const none = renderToStaticMarkup(createElement(ReportFooter, { box, print: false }));
    expect(none).not.toContain("Page ");
  });

  it("every report type goes through the one page engine that draws the footer", () => {
    const src = (f: string) => readFileSync(join(ROOT, "src", f), "utf8");
    const pages = src("components/reports/ReportPages.tsx");
    expect(pages).toContain("<ReportFooter");
    expect(pages).toContain("footerBox(settings)");
    expect(pages).not.toMatch(/Page \{i \+ 1\} of/);
    // Kasama sa sukat ang margin ng pamagat at pirmahan (dati, ~16 px ang hindi nabibilang kaya lumalampas ang row)
    expect(pages).toContain('<div data-m="title" style={{ display: "flow-root" }}>');
    expect(pages).toContain('<div data-m="sign" style={{ display: "flow-root" }}>');
    for (const sheet of ["AnnualSheet.tsx", "HteSheet.tsx", "ListSheet.tsx"]) {
      const s = src(`components/reports/${sheet}`);
      expect(s, sheet).toContain("<ReportPages");
      expect(s, sheet).not.toMatch(/position:\s*"absolute"[^}]*bottom:/);
    }
    // annual → AnnualEditor, hte-* → HteEditor, ang iba → ListBuilder
    const editor = src("pages/coordinator/ReportEditor.tsx") + src("components/reports/AnnualEditor.tsx");
    expect(REPORT_TYPES.length).toBe(9);
    expect(editor).toMatch(/AnnualEditor|HteEditor|ListBuilder/);
    for (const e of ["AnnualEditor.tsx", "HteEditor.tsx", "ListBuilder.tsx"]) {
      expect(src(`components/reports/${e}`), e).toMatch(/<(AnnualSheet|HteSheet|ListSheet)/);
      expect(src(`components/reports/${e}`), e).toContain('label="Closing text"');
    }
  });
});

const DOC: ExcelDocument = {
  title: "List of Students",
  context: { collegeName: "Demo College", programName: "Demo Program", semesterName: "Demo Semester" } as ExcelDocument["context"],
  page: { orientation: "portrait", paper: "long" },
  tables: [{
    columns: [{ label: "NO.", kind: "number" }, { label: "NAME" }],
    rows: Array.from({ length: 120 }, (_, i) => ({ cells: [String(i + 1), `Demo Student ${i + 1}`] })),
  }],
};
const JPEG = new Uint8Array(readFileSync(join(ROOT, "public", FOOTER_SRC.print)));

describe("Batch 20: Excel footer picture", () => {
  it("adds a real page-footer picture that Excel prints on every page, and the file still opens", async () => {
    const { data, added } = await excelWithFooter(DOC, ExcelJS as never, JPEG);
    expect(added).toBe(true);
    const files = unzipSync(data);
    const sheet = strFromU8(files["xl/worksheets/sheet1.xml"]);
    expect(sheet).toMatch(/<headerFooter scaleWithDoc="0" alignWithMargins="1"><oddFooter>&amp;CPage &amp;P of &amp;N&#10;&amp;G<\/oddFooter>/);
    expect(sheet).toMatch(/<legacyDrawingHF r:id="rIdReportFooter"\/>/);
    expect(sheet.indexOf("<legacyDrawingHF")).toBeGreaterThan(sheet.indexOf("</headerFooter>"));
    expect(sheet).toMatch(/<pageSetup[^>]*paperSize="14"[^>]*orientation="portrait"/);
    expect(strFromU8(files["xl/worksheets/_rels/sheet1.xml.rels"])).toContain('Target="../drawings/vmlDrawingHF1.vml"');
    const vml = strFromU8(files["xl/drawings/vmlDrawingHF1.vml"]);
    expect(vml).toContain('id="CF"');
    const layout = excelPageLayout(DOC.page!);
    expect(vml).toContain(`width:${layout.picture.widthPt.toFixed(1)}pt`);
    // Pinaliit dahil pinalalaki ito ng Excel nang ~16/15 sa print (sinukat sa tunay na Excel); kasya rin sa A4 portrait
    expect(layout.picture.widthPt * EXCEL_HF_GROWTH).toBeCloseTo((210 / 25.4 - 1) * 72, 5);
    expect(strFromU8(files["xl/drawings/_rels/vmlDrawingHF1.vml.rels"])).toContain('Target="../media/report-footer.jpeg"');
    expect(Array.from(files["xl/media/report-footer.jpeg"])).toEqual(Array.from(JPEG));
    const types = strFromU8(files["[Content_Types].xml"]);
    expect(types).toContain('Extension="vml"');
    expect(types).toContain('Extension="jpeg"');
    // Nababasa ulit ng ExcelJS, kumpleto ang mga row
    const book = new ExcelJS.Workbook();
    await book.xlsx.load(data.slice().buffer as ArrayBuffer);
    expect(book.worksheets[0].rowCount).toBeGreaterThan(120);
    expect(book.worksheets[0].pageSetup.paperSize).toBe(14);
  });

  it("uses A4 and landscape from the report, with a wider picture and a bottom margin that fits it", () => {
    const l = excelPageLayout({ orientation: "landscape", paper: "a4" });
    expect(l.paperSize).toBe(9);
    // Hindi lalampas sa Letter landscape (11 in) kahit A4 o Long bond ang report
    expect(l.picture.widthPt * EXCEL_HF_GROWTH).toBeCloseTo((11 - 1) * 72, 3);
    for (const paper of ["long", "a4"] as const) for (const orientation of ["portrait", "landscape"] as const) {
      const x = excelPageLayout({ paper, orientation });
      const printed = (x.picture.widthPt * EXCEL_HF_GROWTH) / 72;
      expect(printed, `${paper} ${orientation}`).toBeLessThanOrEqual(EXCEL_SAFE_WIDTH[orientation] - 1 + 1e-9);
      expect(printed, `${paper} ${orientation}`).toBeLessThanOrEqual(paperInches({ paper, orientation }).width - 1 + 1e-9);
    }
    expect(l.picture.widthPt / l.picture.heightPt).toBeCloseTo(FOOTER_ASPECT, 3);
    expect(l.margins.bottom).toBeGreaterThan(l.margins.footer + (l.picture.heightPt * EXCEL_HF_GROWTH) / 72 + 0.25);
  });

  it("delivers the file without the picture, never a broken file, when anything goes wrong", async () => {
    const base = await buildExcel(DOC, ExcelJS as never);
    const notJpeg = await withFooterPicture(base, { jpeg: new Uint8Array([1, 2, 3, 4]), widthPt: 10, heightPt: 1 });
    expect(notJpeg).toEqual({ data: base, added: false });
    expect((await withFooterPicture(base, null)).added).toBe(false);
    const broken = await withFooterPicture(new Uint8Array([80, 75, 3, 4, 0, 0]), { jpeg: JPEG, widthPt: 10, heightPt: 1 });
    expect(broken.added).toBe(false);
    const failedCheck = await withFooterPicture(base, { jpeg: JPEG, widthPt: 10, heightPt: 1 }, async () => {
      throw new Error("cannot open");
    });
    expect(failedCheck).toEqual({ data: base, added: false });
    // Dalawang beses: tumatanggi ang pangalawa (may footer drawing na), ang unang file ang ibinabalik
    const once = await withFooterPicture(base, { jpeg: JPEG, widthPt: 10, heightPt: 1 });
    expect(() => addFooterPictureParts(unzipSync(once.data), { jpeg: JPEG, widthPt: 10, heightPt: 1 })).toThrow();
    // Ang file na walang larawan ay buo pa rin at may "Page N of M"
    const book = new ExcelJS.Workbook();
    await book.xlsx.load(base.slice().buffer as ArrayBuffer);
    expect(book.worksheets[0].headerFooter.oddFooter).toBe("&CPage &P of &N");
  });
});
