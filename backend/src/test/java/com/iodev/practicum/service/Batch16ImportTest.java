package com.iodev.practicum.service;

import com.iodev.practicum.controller.StudentAuthController;
import com.iodev.practicum.dto.LoginRequest;
import com.iodev.practicum.model.*;
import com.iodev.practicum.service.StudentImportService.*;
import com.iodev.practicum.util.DefaultPassword;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 16: import ng listahan ng klase gamit ang gawa-gawang fixture (40 row, walang totoong tao) na kahugis ng
 * totoong listahan (#, Student ID, Last Name, First Name, MI, Course, Year, Sex at Birth). Ang Subject code ay nasa
 * unang hakbang (C288). Totoong MySQL, naka-rollback.
 */
@SpringBootTest
@Transactional
class Batch16ImportTest {

    @PersistenceContext private EntityManager em;
    @Autowired private StudentImportService imports;
    @Autowired private StudentAuthController auth;

    private static final Path FIXTURE = Path.of("src/test/resources/import/class-list-quirks.csv");
    /** Ang Subject code ng klase (unang hakbang ng import) */
    private static final String SUBJECT = "C288";

    private record Ctx(TestData t, Semester sem, Coordinator c) {}

    private Ctx ctx() {
        TestData t = new TestData(em);
        return new Ctx(t, t.semester("Import " + t.tag), t.coordinator("imp"));
    }

    /** Ang mga row ng read, ayon sa mapping (kagaya ng ginagawa ng UI) */
    private static List<ImportRow> rows(ReadResult r) {
        List<ImportRow> out = new ArrayList<>();
        for (ReadRow row : r.rows()) {
            out.add(new ImportRow(row.line(), cell(r, row, "studentNumber"), cell(r, row, "lastname"),
                    cell(r, row, "firstname"), cell(r, row, "middleName"), cell(r, row, "gender"),
                    cell(r, row, "course"), cell(r, row, "subjectCode"), cell(r, row, "year"), cell(r, row, "email"),
                    cell(r, row, "contact")));
        }
        return out;
    }

    private static String cell(ReadResult r, ReadRow row, String field) {
        Integer i = r.mapping().get(field);
        return i == null ? "" : row.cells().get(i);
    }

    private static byte[] xlsxOf(List<List<String>> table) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sh = wb.createSheet("Class");
            for (int r = 0; r < table.size(); r++) {
                Row row = sh.createRow(r);
                for (int c = 0; c < table.get(r).size(); c++) {
                    String v = table.get(r).get(c);
                    // Ang Year at # ay numero sa Excel (kagaya ng karaniwang listahan)
                    if (r > 0 && (c == 0 || c == 6)) row.createCell(c).setCellValue(Double.parseDouble(v));
                    else row.createCell(c).setCellValue(v);
                }
            }
            wb.write(out);
            return out.toByteArray();
        }
    }

    @Test
    void syntheticClassListImportsCleanlyFromCsvAndXlsx() throws Exception {
        Ctx x = ctx();
        byte[] csv = Files.readAllBytes(FIXTURE);
        ReadResult read = imports.read("class-list-quirks.csv", csv);
        assertEquals(40, read.rows().size());
        assertFalse(read.needsMapping(), "all required columns are recognised");
        assertTrue(read.unmatched().isEmpty(), "# is ignored, Sex at Birth is Gender, MI is Middle name");
        assertFalse(read.ansi());

        CheckResult check = imports.check(x.c(), new CheckRequest(x.sem().getId(), SUBJECT, rows(read), false));
        assertEquals(new Counts(40, 0, 0), check.counts(), () -> check.rows().stream()
                .filter(r -> !r.messages().isEmpty()).map(r -> r.line() + " " + r.messages()).toList().toString());
        CheckedRow first = check.rows().get(0);
        assertEquals("DELA CRUZ", first.values().get("lastname"), "kept exactly as written");
        assertEquals("P", first.values().get("middleInitial"));
        assertEquals("Male", first.values().get("gender"));
        assertEquals("3rd Year", first.values().get("year"));
        assertEquals("BSIT", first.values().get("course"), "Course code from the file");
        assertEquals(SUBJECT, first.values().get("subjectCode"), "Subject code from step 1");

        CommitResult done = imports.commit(x.c(), new CommitRequest(x.sem().getId(), SUBJECT, UUID.randomUUID().toString(),
                rows(read), false, true));
        assertEquals(40, done.created());
        assertEquals(0, done.failed() + done.skipped());
        assertTrue(done.results().stream().allMatch(r -> "CREATED".equals(r.result()) && SUBJECT.equals(r.subjectCode())
                && "BSIT".equals(r.course())));
        em.flush();
        assertEquals(40L, em.createQuery("select count(s) from Student s where s.semester.id = :sem "
                        + "and s.ojtSubjectCode = :sub and s.subjectCode = 'BSIT'", Long.class)
                .setParameter("sem", x.sem().getId()).setParameter("sub", SUBJECT).getSingleResult());

        // Ang parehong listahan bilang .xlsx (sa ibang semester): parehong resulta
        Ctx y = ctx();
        List<List<String>> table = new ArrayList<>();
        for (String line : new String(csv, StandardCharsets.UTF_8).split("\r\n")) {
            table.add(Arrays.stream(line.split(",", -1)).map(v -> v.replace("\"", "")).toList());
        }
        ReadResult xr = imports.read("class.xlsx", xlsxOf(table));
        assertEquals(40, xr.rows().size());
        assertEquals("2099-10001", cell(xr, xr.rows().get(0), "studentNumber"));
        assertEquals("1", xr.rows().get(0).cells().get(0));
        assertEquals(new Counts(40, 0, 0),
                imports.check(y.c(), new CheckRequest(y.sem().getId(), SUBJECT, rows(xr), false)).counts());
    }

    @Test
    void importedStudentIsReadyForSetupWithTheDefaultPassword() {
        Ctx x = ctx();
        // Maliit na titik sa file: nagiging malaki; ang Subject code sa row ang nasusunod; dalawang numero
        ImportRow row = new ImportRow(2, "2099-20001", "PEÑAFLOR", "MARIA LOURDES", "Santos", "female", "bsit",
                "c223-c224", "4th", "Maria.P@Example.test", "0917 123 4567 / 0928 765 4321");
        CheckResult check = imports.check(x.c(), new CheckRequest(x.sem().getId(), SUBJECT, List.of(row), false));
        assertEquals("WARNING", check.rows().get(0).status());
        assertEquals("Middle name shortened to the initial 'S'.", check.rows().get(0).messages().get(0).text());
        assertEquals("BSIT", check.rows().get(0).values().get("course"));
        assertEquals("C223-C224", check.rows().get(0).values().get("subjectCode"));
        assertEquals("0917 123 4567 / 0928 765 4321", check.rows().get(0).values().get("contact"));

        String importId = UUID.randomUUID().toString();
        CommitResult done = imports.commit(x.c(), new CommitRequest(x.sem().getId(), SUBJECT, importId, List.of(row),
                false, true));
        assertEquals(1, done.created());
        assertEquals("2021-00123JD", done.example());
        em.flush();
        Student s = em.find(Student.class, done.results().get(0).studentId());
        assertEquals(Student.IMPORTED, s.getAccountState());
        assertEquals(Student.SOURCE_IMPORT, s.getRecordSource());
        assertEquals(importId, s.getRecordImportId());
        assertEquals("BSIT", s.getSubjectCode());
        assertEquals("C223-C224", s.getOjtSubjectCode());
        assertEquals("0917 123 4567", s.getContact(), "the first number is the primary one");
        assertEquals(List.of("0917 123 4567", "0928 765 4321"), com.iodev.practicum.util.ContactNumbers.of(s));
        assertEquals("maria.p@example.test", s.getEmail());
        assertNull(s.getEmailVerifiedAt(), "an email from the list is never confirmed");
        assertNotNull(s.getDefaultPasswordExpiresAt());
        assertTrue(s.hasTemporaryPassword());
        assertEquals(1L, em.createQuery("select count(e) from StudentAccountEvent e where e.studentId = :id and e.type = :t", Long.class)
                .setParameter("id", s.getId()).setParameter("t", StudentAccountEvent.IMPORTED).getSingleResult());

        LoginRequest login = new LoginRequest();
        login.setEmail("2099-20001");
        login.setPassword("2099-20001MP");
        MockHttpServletRequest http = new MockHttpServletRequest();
        http.setRemoteAddr("10.77.0.1");
        assertTrue(auth.login(login, http).getBody() instanceof StudentAuthController.SetupRequired);
        assertEquals("2099-20001MP", DefaultPassword.of(s), "Ñ folds to N only inside the password rule");

        // Inulit ang parehong chunk (naputol ang koneksyon): "Already imported", walang doble
        CommitResult again = imports.commit(x.c(), new CommitRequest(x.sem().getId(), SUBJECT, importId, List.of(row),
                false, true));
        assertEquals(0, again.created());
        assertEquals(1, again.skipped());
        assertEquals("Already imported.", again.results().get(0).reason());
    }

    @Test
    void everyRowProblemHasAPlainReason() {
        Ctx x = ctx();
        Student existing = x.t().student(x.c(), x.sem(), "2099-30009", "For Approval", null);
        existing.setEmail("taken-" + x.t().tag + "@example.test");
        em.flush();
        List<ImportRow> rows = List.of(
                new ImportRow(2, "", "A", "B", "", "M", "BSIT", "", "", "", ""),
                new ImportRow(3, "2099-30001", "CRUZ", "ANA", "", "", "", "C223#", "", "", ""),
                new ImportRow(4, "2099-30002", "REYES", "LEO", "", "M", "BSIT", "", "", "bad-email", ""),
                new ImportRow(5, "2099-30002", "SANTOS", "MIA", "", "F", "BSIT", "", "", "", ""),
                new ImportRow(6, "2099-30009", "LUNA", "ELI", "", "M", "BSIT", "", "", "", ""),
                new ImportRow(7, "2099-30010", "123", "ROY", "", "M", "BSIT", "", "", existing.getEmail(), ""),
                new ImportRow(8, "2099 30011", "GO", "TY", "", "X", "BSIT", "", "9", "", "12"));
        CheckResult check = imports.check(x.c(), new CheckRequest(x.sem().getId(), SUBJECT, rows, false));
        assertEquals(7, check.counts().error());
        Map<Integer, List<String>> texts = new HashMap<>();
        for (CheckedRow r : check.rows()) texts.put(r.line(), r.messages().stream().map(Message::text).toList());
        assertTrue(texts.get(2).contains("Student ID is missing."));
        assertTrue(texts.get(3).containsAll(List.of("Sex at birth is missing.",
                "Subject code can only have letters, numbers, -, /, commas, & and spaces.")));
        assertEquals(x.t().program.getAbbreviation().toUpperCase(), check.rows().get(1).values().get("course"),
                "a blank Course code uses the program code, with no message");
        assertFalse(texts.get(3).stream().anyMatch(t -> t.startsWith("Course")));
        assertTrue(texts.get(4).contains("This Student ID appears again in row 5."));
        assertTrue(texts.get(4).contains("Email doesn't look right (example: juan@gmail.com)."));
        assertTrue(texts.get(6).contains("Student ID 2099-30009 is already in this semester."));
        assertTrue(texts.get(7).contains("Last name must contain at least one letter."));
        assertTrue(texts.get(7).contains("This email is already used by another account."));
        assertTrue(texts.get(8).containsAll(List.of("Student ID can only have letters, numbers, - and /.",
                "Sex at birth must be Male or Female.", "Year must be 1st to 5th Year.",
                "Contact number 12 looks unusual; check it.")));
        assertEquals(x.t().program.getAbbreviation().toUpperCase(), check.defaultCourse(), "used for a blank Course code");

        // Ang commit ay hindi nagtitiwala sa preview: lahat FAILED na may dahilan, walang nagawa
        CommitResult done = imports.commit(x.c(), new CommitRequest(x.sem().getId(), SUBJECT, null, rows, false, true));
        assertEquals(0, done.created());
        assertEquals(7, done.failed());
        assertTrue(done.results().stream().allMatch(r -> r.reason() != null && !r.reason().isBlank()));
    }

    @Test
    void chunkLimitAttestationAndFileLimits() {
        Ctx x = ctx();
        List<ImportRow> many = new ArrayList<>();
        for (int i = 0; i < 52; i++) {
            many.add(new ImportRow(i + 2, "2099-4" + String.format("%04d", i), "LAST", "FIRST", "", "M", "BSIT", "", "", "", ""));
        }
        CommitResult done = imports.commit(x.c(), new CommitRequest(x.sem().getId(), SUBJECT, null, many, false, true));
        assertEquals(50, done.created());
        assertEquals(2, done.failed());
        assertEquals("Not processed (max 50 per request).", done.results().get(51).reason());

        assertThrows(ActionException.class, () -> imports.commit(x.c(),
                new CommitRequest(x.sem().getId(), SUBJECT, null, many.subList(0, 1), false, false)), "attestation is required");
        // Ang Subject code ng unang hakbang ay kailangan (check at commit)
        for (String blank : Arrays.asList(null, "", "  ")) {
            ActionException e = assertThrows(ActionException.class, () -> imports.check(x.c(),
                    new CheckRequest(x.sem().getId(), blank, many.subList(0, 1), false)));
            assertEquals("Please type the subject code first.", e.getMessage());
            assertThrows(ActionException.class, () -> imports.commit(x.c(),
                    new CommitRequest(x.sem().getId(), blank, null, many.subList(0, 1), false, true)));
        }
        ActionException big = assertThrows(ActionException.class, () -> imports.read("big.csv", new byte[3 * 1024 * 1024]));
        assertTrue(big.getMessage().contains("The limit is 2 MB"));
        StringBuilder sb = new StringBuilder("Student ID,Last name,First name,Gender,Course code\r\n");
        for (int i = 0; i < 501; i++) sb.append("2099-5").append(i).append(",A,B,M,BSIT\r\n");
        ActionException rowsErr = assertThrows(ActionException.class,
                () -> imports.read("many.csv", sb.toString().getBytes(StandardCharsets.UTF_8)));
        assertEquals("This file has 501 student rows. The limit is 500 per file. Split it into two files.", rowsErr.getMessage());
        assertThrows(ActionException.class, () -> imports.read("old.xls", new byte[10]));
    }

    @Test
    void windowsAnsiFileIsReadAndFlagged() {
        Ctx x = ctx();
        String text = "Student ID;Surname;Given name;Sex;Program;Section\r\n2099-60001;PEÑA;NIÑO;M;BSIT;2B\r\n";
        ReadResult read = imports.read("ansi.csv", text.getBytes(Charset.forName("windows-1252")));
        assertTrue(read.ansi());
        assertEquals(StudentImportService.ANSI_WARNING, read.fileWarning());
        assertEquals("PEÑA", read.rows().get(0).cells().get(1));
        assertNull(read.mapping().get("subjectCode"), "Section is not matched to anything by itself");
        assertTrue(read.unmatched().contains("Section"));
        CheckResult check = imports.check(x.c(), new CheckRequest(x.sem().getId(), SUBJECT, rows(read), true));
        assertEquals("Check the spelling of ñ/accents.", check.rows().get(0).messages().get(0).text());
        assertEquals(SUBJECT, check.rows().get(0).values().get("subjectCode"));
    }

    @Test
    void contactCellMayHoldSeveralNumbers() {
        Ctx x = ctx();
        ImportRow six = new ImportRow(2, "2099-80001", "LIM", "ANA", "", "F", "", "",
                "", "", "0917 000 0001; 0917 000 0002, 0917 000 0003 / 0917 000 0004 / 0917 000 0005 / 0917 000 0006");
        ImportRow same = new ImportRow(3, "2099-80002", "UY", "BEN", "", "M", "", "",
                "", "", "0917 000 0001 / 09170000001");
        CheckResult check = imports.check(x.c(), new CheckRequest(x.sem().getId(), "c223, c224", List.of(six, same), false));
        assertEquals("WARNING", check.rows().get(0).status());
        assertEquals("Only the first 5 numbers were kept.", check.rows().get(0).messages().get(0).text());
        assertEquals(5, check.rows().get(0).values().get("contact").split(" / ").length);
        assertEquals("C223, C224", check.rows().get(0).values().get("subjectCode"), "commas are allowed, upper-cased");
        assertEquals("OK", check.rows().get(1).status());
        assertEquals("0917 000 0001", check.rows().get(1).values().get("contact"), "the same number twice is kept once");
    }

    @Test
    void unknownHeadersNeedMapping() {
        ReadResult read = imports.read("odd.csv", "Pangalan,Apelyido,Course & Section,ID\r\nJUAN,CRUZ,BSIT 4A,2099-7\r\n"
                .getBytes(StandardCharsets.UTF_8));
        assertTrue(read.needsMapping());
        assertEquals(List.of("Course & Section"), read.unmatched(), "course & section is not a synonym any more");
    }
}
