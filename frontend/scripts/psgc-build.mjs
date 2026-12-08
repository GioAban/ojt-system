#!/usr/bin/env node
// Batch 29: ginagawa ang listahan ng lugar ng app mula sa PSGC publication file ng PSA.
//
//   node scripts/psgc-build.mjs <PSGC file .xlsx o .csv> --version "PSGC 2026 Q3"
//   (--out-dir <folder>: isulat sa ibang folder para silipin muna; hindi ginagalaw ang app)
//
// Isinusulat (pareho ang pinanggalingan, kaya hindi magkaiba ang frontend at backend):
//   frontend/public/psgc/index.json            (province at city / municipality)
//   frontend/public/psgc/<provinceCode>.json   (mga barangay ng isang province)
//   backend/src/main/resources/psgc/psgc.json.gz (para sa pagsusuri sa server)
// Humihinto (walang isinusulat) kapag may problema, hal. HUC na hindi alam ang province.
import { mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { dirname, extname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { gzipSync } from "node:zlib";
import { buildPsgc, cellText, parseCsv, rowsFromTable } from "./psgc-core.mjs";

function arg(name) {
  const i = process.argv.indexOf(name);
  return i > 0 ? process.argv[i + 1] : undefined;
}

const here = dirname(fileURLToPath(import.meta.url));
const frontend = resolve(here, "..");
const preview = arg("--out-dir");
const outDir = preview ? resolve(preview, "psgc") : join(frontend, "public", "psgc");
const backendFile = preview ? resolve(preview, "psgc.json.gz")
  : resolve(frontend, "..", "backend", "src", "main", "resources", "psgc", "psgc.json.gz");

const input = process.argv[2];
const version = arg("--version");
if (!input || input.startsWith("--") || !version) {
  console.error('Usage: node scripts/psgc-build.mjs <PSGC file .xlsx or .csv> --version "PSGC 2026 Q3"');
  process.exit(2);
}

async function readTable(file) {
  const ext = extname(file).toLowerCase();
  if (ext === ".csv") return parseCsv(readFileSync(file, "utf8"));
  if (ext === ".xlsx") {
    const { default: ExcelJS } = await import("exceljs");
    const wb = new ExcelJS.Workbook();
    await wb.xlsx.readFile(file);
    // Ang sheet na may "PSGC" sa pangalan, o ang may pinakamaraming hanay
    const sheets = wb.worksheets;
    const sheet = sheets.find((s) => /^psgc$/i.test(s.name.trim()))
      ?? [...sheets].sort((a, b) => b.rowCount - a.rowCount)[0];
    const table = [];
    sheet.eachRow({ includeEmpty: false }, (row) => {
      const cells = [];
      for (let c = 1; c <= row.cellCount; c++) cells.push(cellText(row.getCell(c).value));
      table.push(cells);
    });
    return table;
  }
  throw new Error("Use the PSA file as .xlsx, or save it as .csv.");
}

const kb = (n) => `${(n / 1024).toFixed(1)} KB`;
const table = await readTable(resolve(input));
const rows = rowsFromTable(table);
const { index, provinceFiles, backend, problems, applied, regions } = buildPsgc(rows, {
  version,
  source: `Philippine Statistics Authority, Philippine Standard Geographic Code (${version})`,
});

if (problems.length > 0) {
  console.error(`Stopped: ${problems.length} problem(s). Nothing was written.`);
  for (const p of problems.slice(0, 50)) console.error(" - " + p);
  if (problems.length > 50) console.error(` … and ${problems.length - 50} more.`);
  process.exit(1);
}

// Pinapalitan ang buong folder (walang lumang province file na maiiwan)
mkdirSync(outDir, { recursive: true });
for (const f of readdirSync(outDir)) if (f.endsWith(".json")) rmSync(join(outDir, f));
writeFileSync(join(outDir, "index.json"), JSON.stringify(index));
let biggest = 0;
let total = Buffer.byteLength(JSON.stringify(index));
for (const [code, data] of Object.entries(provinceFiles)) {
  const text = JSON.stringify(data);
  biggest = Math.max(biggest, Buffer.byteLength(text));
  total += Buffer.byteLength(text);
  writeFileSync(join(outDir, `${code}.json`), text);
}
mkdirSync(dirname(backendFile), { recursive: true });
const gz = gzipSync(Buffer.from(JSON.stringify(backend)), { level: 9 });
writeFileSync(backendFile, gz);

for (const a of applied) console.log("rule  " + a);
const nCities = index.provinces.reduce((n, p) => n + p.cities.length, 0);
const nBarangays = backend.provinces.reduce((n, p) => n + p.cities.reduce((m, c) => m + c.barangays.length, 0), 0);
console.log(`${version}: ${regions} regions, ${index.provinces.length} provinces, ${nCities} cities / municipalities, ${nBarangays} barangays.`);
// Laki ng bawat province file (ang kinukuha kapag pinili ang province)
const sizes = index.provinces.map((p) => ({ p, bytes: Buffer.byteLength(JSON.stringify(provinceFiles[p.code])) }))
  .sort((a, b) => b.bytes - a.bytes);
for (const { p, bytes } of sizes) {
  const nb = Object.values(provinceFiles[p.code].cities).reduce((n, l) => n + l.length, 0);
  console.log(`  ${p.code}.json  ${kb(bytes).padStart(9)}  ${String(p.cities.length).padStart(3)} cities  ${String(nb).padStart(5)} barangays  ${p.name}`);
}
console.log(`Frontend: index ${kb(Buffer.byteLength(JSON.stringify(index)))}, ${Object.keys(provinceFiles).length} province files `
  + `(largest ${kb(biggest)}), ${kb(total)} in all. Backend: ${kb(gz.length)} gzipped.`);
