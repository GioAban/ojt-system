/**
 * Batch 16: CSV na ligtas buksan sa Excel (kapareho ng SafeText ng server, Batch 13). Ang cell na nagsisimula sa
 * = + - @ (o tab/CR) ay may ' sa unahan, maliban kung buong numero ng telepono ito (hal. +63 917 123 4567).
 */
const RISKY = /^[=+@\t\r-]/;
const PHONE = /^\+?[0-9][0-9 -]{6,19}$/;

export function safeCell(value: unknown): string {
  const v = value == null ? "" : String(value);
  const guarded = RISKY.test(v) && !PHONE.test(v) ? `'${v}` : v;
  return /[",\r\n]/.test(guarded) ? `"${guarded.replace(/"/g, '""')}"` : guarded;
}

/** Buong CSV (may BOM para tama ang ñ sa Excel, CRLF) */
export function toCsv(headers: string[], rows: unknown[][]): string {
  return "﻿" + [headers, ...rows].map((r) => r.map(safeCell).join(",")).join("\r\n") + "\r\n";
}

export function downloadText(text: string, name: string, type = "text/csv;charset=utf-8") {
  const url = URL.createObjectURL(new Blob([text], { type }));
  const a = document.createElement("a");
  a.href = url;
  a.download = name;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}
