// Batch 20: larawan sa footer ng BAWAT naka-print na pahina ng Excel (header/footer picture, "&G").
// Hindi ito kaya ng ExcelJS (text lang ang header/footer nito), kaya idinadagdag dito ang mga bahaging ginagamit mismo
// ng Excel: isang VML drawing (vmlDrawingHF), ang mga relationship nito, ang JPEG sa xl/media at <legacyDrawingHF>.
// Ligtas: kapag may pumalya, ibinabalik ang orihinal na file (walang larawan), hindi kailanman sirang file.

import { strFromU8, strToU8, unzipSync, zipSync, type Unzipped } from "fflate";

const SHEET = "xl/worksheets/sheet1.xml";
const SHEET_RELS = "xl/worksheets/_rels/sheet1.xml.rels";
const VML = "xl/drawings/vmlDrawingHF1.vml";
const VML_RELS = "xl/drawings/_rels/vmlDrawingHF1.vml.rels";
const MEDIA = "xl/media/report-footer.jpeg";
const TYPES = "[Content_Types].xml";
const REL_ID = "rIdReportFooter";
const REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

export interface FooterPicture {
  /** Ang JPEG (kopyang pang-print) */
  jpeg: Uint8Array;
  /** Sukat sa points (1/72 in): lapad = lapad sa pagitan ng mga margin ng papel */
  widthPt: number;
  heightPt: number;
}

/** Mga elementong dapat nasa PAGKATAPOS ng <legacyDrawingHF> sa worksheet (ayon sa ayos ng OOXML) */
const AFTER_HF = ["<picture", "<oleObjects", "<controls", "<webPublishItems", "<tableParts", "<extLst", "</worksheet>"];

function vml(p: FooterPicture) {
  const w = p.widthPt.toFixed(1);
  const h = p.heightPt.toFixed(1);
  return `<xml xmlns:v="urn:schemas-microsoft-com:vml" xmlns:o="urn:schemas-microsoft-com:office:office" xmlns:x="urn:schemas-microsoft-com:office:excel">
 <o:shapelayout v:ext="edit"><o:idmap v:ext="edit" data="1"/></o:shapelayout>
 <v:shapetype id="_x0000_t75" coordsize="21600,21600" o:spt="75" o:preferrelative="t" path="m@4@5l@4@11@9@11@9@5xe" filled="f" stroked="f">
  <v:stroke joinstyle="miter"/>
  <v:formulas>
   <v:f eqn="if lineDrawn pixelLineWidth 0"/><v:f eqn="sum @0 1 0"/><v:f eqn="sum 0 0 @1"/><v:f eqn="prod @2 1 2"/>
   <v:f eqn="prod @3 21600 pixelWidth"/><v:f eqn="prod @3 21600 pixelHeight"/><v:f eqn="sum @0 0 1"/><v:f eqn="prod @6 1 2"/>
   <v:f eqn="prod @7 21600 pixelWidth"/><v:f eqn="sum @8 21600 0"/><v:f eqn="prod @7 21600 pixelHeight"/><v:f eqn="sum @10 21600 0"/>
  </v:formulas>
  <v:path o:extrusionok="f" gradientshapeok="t" o:connecttype="rect"/>
  <o:lock v:ext="edit" aspectratio="t"/>
 </v:shapetype>
 <v:shape id="CF" o:spid="_x0000_s1025" type="#_x0000_t75" style="position:absolute;margin-left:0;margin-top:0;width:${w}pt;height:${h}pt;z-index:1">
  <v:imagedata o:relid="rId1" o:title="report-footer"/>
  <o:lock v:ext="edit" rotation="t"/>
 </v:shape>
</xml>`;
}

function rels(body: string) {
  return `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${body}</Relationships>`;
}

/** Idinadagdag ang "&G" sa footer (gitna) at ang mga bahagi ng larawan. Nagta-throw kapag hindi tugma ang anyo. */
export function addFooterPictureParts(files: Unzipped, p: FooterPicture): Unzipped {
  const out: Unzipped = { ...files };
  let sheet = strFromU8(files[SHEET] ?? new Uint8Array());
  if (!sheet.includes("<worksheet")) throw new Error("worksheet not found");
  if (sheet.includes("<legacyDrawingHF")) throw new Error("the sheet already has a header/footer drawing");
  if (!/<oddFooter>[^<]*<\/oddFooter>/.test(sheet)) throw new Error("no footer to extend");
  if (!sheet.includes(`xmlns:r="${REL_NS}"`)) {
    sheet = sheet.replace("<worksheet ", `<worksheet xmlns:r="${REL_NS}" `);
  }
  // Ang larawan sa ilalim ng numero ng pahina; hindi lumiliit kasabay ng "fit to page"
  sheet = sheet
    .replace(/<oddFooter>([^<]*)<\/oddFooter>/, (_, text: string) => `<oddFooter>${text}&#10;&amp;G</oddFooter>`)
    .replace(/<headerFooter(\s[^>]*)?>/, '<headerFooter scaleWithDoc="0" alignWithMargins="1">');
  const at = Math.min(...AFTER_HF.map((t) => sheet.indexOf(t)).filter((i) => i >= 0));
  if (!Number.isFinite(at)) throw new Error("no place for the footer drawing");
  sheet = `${sheet.slice(0, at)}<legacyDrawingHF r:id="${REL_ID}"/>${sheet.slice(at)}`;
  out[SHEET] = strToU8(sheet);

  const rel = `<Relationship Id="${REL_ID}" Type="${REL_NS}/vmlDrawing" Target="../drawings/vmlDrawingHF1.vml"/>`;
  const sheetRels = files[SHEET_RELS] ? strFromU8(files[SHEET_RELS]) : null;
  if (sheetRels) {
    if (sheetRels.includes(`Id="${REL_ID}"`)) throw new Error("relationship id already used");
    out[SHEET_RELS] = strToU8(sheetRels.replace("</Relationships>", `${rel}</Relationships>`));
  } else {
    out[SHEET_RELS] = strToU8(rels(rel));
  }
  if (files[VML] || files[VML_RELS] || files[MEDIA]) throw new Error("footer parts already exist");
  out[VML] = strToU8(vml(p));
  out[VML_RELS] = strToU8(rels(`<Relationship Id="rId1" Type="${REL_NS}/image" Target="../media/report-footer.jpeg"/>`));
  out[MEDIA] = new Uint8Array(p.jpeg);

  let types = strFromU8(files[TYPES] ?? new Uint8Array());
  if (!types.includes("<Types")) throw new Error("content types not found");
  if (!/Extension="vml"/i.test(types)) {
    types = types.replace("</Types>", '<Default Extension="vml" ContentType="application/vnd.openxmlformats-officedocument.vmlDrawing"/></Types>');
  }
  if (!/Extension="jpeg"/i.test(types)) {
    types = types.replace("</Types>", '<Default Extension="jpeg" ContentType="image/jpeg"/></Types>');
  }
  out[TYPES] = strToU8(types);
  return out;
}

/** JPEG ba talaga (FF D8 FF) */
export const isJpeg = (b: Uint8Array) => b.length > 3 && b[0] === 0xff && b[1] === 0xd8 && b[2] === 0xff;

/**
 * Ang buong hakbang, ligtas: { data, added }. Kapag may anumang mali (hindi JPEG, ibang anyo ng file, sirang zip, o
 * hindi pumasa sa `check`), ang orihinal ang ibinabalik at added = false.
 */
export async function withFooterPicture(
  xlsx: Uint8Array,
  picture: FooterPicture | null,
  check?: (data: Uint8Array) => Promise<void>,
): Promise<{ data: Uint8Array; added: boolean }> {
  if (!picture || !isJpeg(picture.jpeg)) return { data: xlsx, added: false };
  try {
    const patched = zipSync(addFooterPictureParts(unzipSync(xlsx), picture), { level: 6 });
    if (check) await check(patched);
    return { data: patched, added: true };
  } catch (err) {
    console.warn("Report Excel: footer picture skipped", err);
    return { data: xlsx, added: false };
  }
}
