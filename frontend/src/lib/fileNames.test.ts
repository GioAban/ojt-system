import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { FileNameLine, FilePreviewInline } from "@/components/files/FilePreview";
import { NO_FILE_NAME, shownFileName, uploadedFileName } from "@/lib/fileNames";

// Pangalan ng file gaya ng pag-upload ng student, sa mga screen ng coordinator

// CRLF sa checkout sa Windows (core.autocrlf): ang mga pagsusuri ng teksto ay laging may "\n"
const src = (p: string) => readFileSync(resolve(__dirname, "..", p), "utf8").replace(/\r\n/g, "\n");
const UUID = "3f2b8c1e-9a4d-4e7b-8c21-5d6e7f8a9b0c";

describe("uploadedFileName", () => {
  it("keeps the name as the student uploaded it", () => {
    expect(uploadedFileName("Medical-Certificate-Aquino.pdf")).toBe("Medical-Certificate-Aquino.pdf");
    expect(uploadedFileName("Medical cert _Aquino_.pdf")).toBe("Medical cert _Aquino_.pdf");
    const long = `${"Weekly-Report-Week-".repeat(6)}Final.pdf`;
    expect(uploadedFileName(long)).toBe(long);
  });

  it("never shows a storage key or UUID as a name", () => {
    expect(uploadedFileName(`${UUID}-Resume.pdf`)).toBe("Resume.pdf");
    expect(uploadedFileName(`submissions/12/requirement-5/${UUID}-Resume.pdf`)).toBe("Resume.pdf");
    expect(uploadedFileName(`${UUID.toUpperCase()}-Resume.pdf`)).toBe("Resume.pdf");
    expect(uploadedFileName(UUID)).toBeNull();
    expect(uploadedFileName(`${UUID}.pdf`)).toBeNull();
    expect(uploadedFileName(`uploads\\requirements\\${UUID}.jpg`)).toBeNull();
    expect(uploadedFileName(`${UUID}-`)).toBeNull();
  });

  it("no name (older uploads, cached data without the field) gives null, and the label is neutral", () => {
    for (const v of [null, undefined, "", "   ", 5 as unknown as string]) expect(uploadedFileName(v)).toBeNull();
    expect(shownFileName(undefined)).toBe(NO_FILE_NAME);
    expect(NO_FILE_NAME).toBe("Uploaded file");
  });
});

describe("the name line in the viewers", () => {
  const file = (name: string, path = "/x/file") => ({ name, path });

  it("shows the full name, wrapping, with the name as its title", () => {
    const html = renderToStaticMarkup(createElement(FileNameLine, { file: file("Medical-Certificate-Aquino.pdf") }));
    expect(html).toContain("Medical-Certificate-Aquino.pdf");
    expect(html).toContain('title="Medical-Certificate-Aquino.pdf"');
    expect(html).toContain("[overflow-wrap:anywhere]");
    expect(html).not.toContain("truncate");
  });

  it("shows 'Uploaded file' instead of a key, and a link's own title as before", () => {
    expect(renderToStaticMarkup(createElement(FileNameLine, { file: file(`${UUID}.pdf`) }))).toContain(">Uploaded file<");
    expect(renderToStaticMarkup(createElement(FileNameLine, { file: { name: "Link: drive.example.test", url: "https://drive.example.test/x" } })))
      .toContain("Link: drive.example.test");
  });

  it("the inline viewer shows it only when asked (coordinator screens); otherwise the same markup as before", () => {
    const files = [file(`${UUID}-Signed-Evaluation-Form.pdf`)];
    const plain = renderToStaticMarkup(createElement(FilePreviewInline, { files }));
    const named = renderToStaticMarkup(createElement(FilePreviewInline, { files, showFileName: true }));
    expect(plain).not.toContain("data-file-name");
    expect(named).toContain("data-file-name");
    expect(named).toContain(">Signed-Evaluation-Form.pdf<");
    expect(named).not.toContain(UUID);
    // Ang linya lang ang dagdag
    expect(named.replace(/<p data-file-name[^>]*>.*?<\/p>/, "")).toBe(plain);
  });

  it("several files: each tab shows its own name, with the full name as its title", () => {
    const files = [file("Week-1-Report.pdf", "/a"), file(`${UUID}.jpg`, "/b"), file("A-very-long-name-".repeat(5) + "end.pdf", "/c")];
    const named = renderToStaticMarkup(createElement(FilePreviewInline, { files, showFileName: true }));
    expect(named).toContain('title="Week-1-Report.pdf"');
    expect(named).toContain('title="Uploaded file"');
    expect(named).toContain(`title="${"A-very-long-name-".repeat(5)}end.pdf"`);
    const plain = renderToStaticMarkup(createElement(FilePreviewInline, { files }));
    expect(plain).not.toContain("title=");
    expect(plain).toContain(`${UUID}.jpg`);
  });
});

describe("wiring", () => {
  it("the coordinator screens ask for the name", () => {
    const sub = src("pages/coordinator/RequirementSubmissions.tsx");
    expect(sub).toContain("})), files.indexOf(file), { title, showFileName: true });");
    expect(sub).toContain("fullName={fileLabel(f)}");
    expect(sub).toContain('const fileLabel = (f: SubmissionFile) => (f.kind === "LINK" ? f.name : shownFileName(f.name));');
    // Sa telepono, ang mahabang pangalan ay hindi nagpapalapad ng card o ng chip (putol na may ellipsis)
    expect(sub).toContain('<div className="mt-5 grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-3">');
    expect(sub).toContain('<div className="grid grid-cols-1 gap-2 sm:grid-cols-2">\n                    {selected.files.map((f) => (');
    expect(src("components/tracking/ReviewDialog.tsx")).toMatch(/<FilePreviewInline[\s\S]*?showFileName[\s\S]*?\/>/);
    expect(src("components/tracking/ReviewDialog.tsx")).toContain('"grid-cols-[minmax(0,1fr)]",');
    expect(src("components/evaluation/SignedCopyViewer.tsx")).toMatch(/<FilePreviewInline[\s\S]*?showFileName[\s\S]*?\/>/);
  });

  it("the student side and other file lists don't", () => {
    for (const f of ["pages/student/Work.tsx", "components/requirements/ItemCard.tsx", "components/requirements/PeriodFilesSection.tsx",
      "components/requirements/AttachmentPicker.tsx", "components/announcements/AnnouncementFileList.tsx", "components/companies/MoaFilesDialog.tsx",
      "components/companies/edit/MoaFilesPanel.tsx"]) {
      expect(src(f), f).not.toMatch(/showFileName|fullName=|fileNames/);
    }
  });

  it("downloads keep the stored name; the viewer's title and description are as before without the option", () => {
    const fp = src("components/files/FilePreview.tsx");
    expect(fp.match(/saveBlob\(blob\.url!, file\.name\)/g)?.length).toBe(2);
    expect(fp).toContain('<DialogDescription className={description ? undefined : "sr-only"}>');
    expect(fp).toContain("{description ?? `Preview of ${file.name}`}");
    expect(fp).toContain('<DialogTitle className="truncate">{title ?? file.name}</DialogTitle>');
    // Ang hook ay nagpapasa lang ng showFileName kapag hiningi
    expect(src("hooks/useFilePreview.tsx")).toContain("{...(state.showFileName ? { showFileName: true } : {})}");
  });

  it("no backend or storage change", () => {
    expect(src("lib/fileNames.ts")).not.toMatch(/api\.|fetch\(/);
  });
});
