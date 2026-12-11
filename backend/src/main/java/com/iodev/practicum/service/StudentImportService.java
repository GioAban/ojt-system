package com.iodev.practicum.service;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Program;
import com.iodev.practicum.model.Semester;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentAccountEvent;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.util.ContactNumbers;
import com.iodev.practicum.util.DefaultPassword;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.poi.ss.usermodel.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Batch 16: pag-import ng listahan ng klase (Excel o CSV). Ang mga student ay gumagana agad: pansamantalang password
 * (DefaultPassword) na 30 araw, at sa unang sign in ay setup. Tatlong hakbang:
 * read (isang beses ina-upload ang file; mga cell bilang text), check (JSON rows; laging sinusuri ulit) at
 * commit (hanggang 50 bawat request, bawat row ay sariling transaction, walang tahimik na nilalaktawan).
 */
@Service
public class StudentImportService {

    public static final long MAX_BYTES = 2L * 1024 * 1024;
    public static final int MAX_ROWS = 500;
    public static final int MAX_COLS = 30;
    public static final int MAX_CELL = 255;
    public static final int CHUNK = 50;
    public static final int VALID_DAYS = 30;

    public static final String ANSI_WARNING = "This file wasn't saved as UTF-8. We read it as Windows (ANSI). "
            + "Check names with ñ or accents.";

    /** Mga field, sa ayos ng template */
    public static final List<String> FIELDS = List.of("studentNumber", "lastname", "firstname", "middleName", "gender",
            "course", "subjectCode", "year", "email", "contact");
    /** Ang Course code ay opsyonal (blangko = code ng program); ang Subject code ay nasa unang hakbang */
    public static final Set<String> REQUIRED = Set.of("studentNumber", "lastname", "firstname", "gender");

    public static final List<String> TEMPLATE_HEADERS = List.of("Student ID", "Last name", "First name", "Middle name",
            "Sex at birth", "Course", "Subject code", "Year", "Email", "Contact");
    /** Gawa-gawang halimbawa (hindi totoong student) */
    public static final List<String> TEMPLATE_SAMPLE = List.of("2099-00123", "DELA CRUZ", "JUAN CARLOS", "P.", "MALE",
            "BSIT", "", "4", "", "0917 123 4567 / 0928 765 4321");
    public static final String SUBJECT_REQUIRED = "Please type the subject code first.";

    private static final Map<String, String> SYNONYMS = new HashMap<>();
    private static final Set<String> IGNORED = Set.of("", "no", "row", "count");

    static {
        syn("studentNumber", "student id", "student no", "student number", "id number", "id no", "stud no", "school id",
                "id", "student id no", "student id number");
        syn("lastname", "last name", "lastname", "surname", "family name", "apelyido");
        syn("firstname", "first name", "firstname", "given name", "pangalan");
        syn("middleName", "middle name", "middle initial", "mi", "m i", "middlename");
        syn("gender", "gender", "sex", "sex at birth");
        syn("course", "course", "course code", "program", "program code");
        syn("subjectCode", "subject code", "subject", "class code");
        syn("year", "year", "year level", "student year", "yr", "yr level");
        syn("email", "email", "e-mail", "email address", "gmail", "e-mail address");
        syn("contact", "contact", "contact no", "contact number", "mobile", "mobile no", "mobile number", "phone",
                "phone number", "cellphone", "cellphone no", "cp no", "cp number");
    }

    private static void syn(String field, String... names) {
        for (String n : names) SYNONYMS.put(headerKey(n), field);
    }

    /** Pangalan ng column na walang case, espasyo, tuldok, _, -, # at : */
    static String headerKey(String raw) {
        return raw == null ? "" : raw.toLowerCase(Locale.ROOT).replaceAll("[\\s._#:\\-]", "");
    }

    private static final Pattern ID = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9\\-/]{2,49}$");
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern PH_MOBILE = Pattern.compile("^(09\\d{9}|\\+?639\\d{9})$");
    private static final Pattern NON_ASCII_LETTER = Pattern.compile(".*[^\\x00-\\x7F].*");

    // ---------------------------------------------------------------- DTOs

    public record ReadRow(int line, List<String> cells) {}

    public record ReadResult(String fileName, String sheetName, List<String> headers, List<ReadRow> rows,
                             Map<String, Integer> mapping, List<String> unmatched, boolean needsMapping,
                             boolean ansi, String fileWarning) {}

    /** subjectCode: mula sa file (opsyonal); blangko = ang Subject code ng unang hakbang */
    public record ImportRow(Integer line, String studentNumber, String lastname, String firstname, String middleName,
                            String gender, String course, String subjectCode, String year, String email, String contact) {}

    /** subjectCode: ang Subject code ng klase (unang hakbang, kailangan) */
    public record CheckRequest(Long semesterId, String subjectCode, List<ImportRow> rows, Boolean ansi) {}

    public record Message(String field, String level, String text) {}

    public record CheckedRow(int line, Map<String, String> values, String status, List<Message> messages) {}

    public record Counts(int ok, int warning, int error) {}

    /** defaultCourse: ang code ng program ng coordinator (ginagamit kapag blangko ang Course code) */
    public record CheckResult(List<CheckedRow> rows, Counts counts, String defaultCourse) {}

    public record CommitRequest(Long semesterId, String subjectCode, String importId, List<ImportRow> rows, Boolean ansi,
                                Boolean attested) {}

    /** course at subjectCode: ang na-save (o susubukang i-save) para sa result CSV */
    public record CommitItem(int line, String studentNumber, String name, String course, String subjectCode,
                             String result, Long studentId, String reason) {}

    public record CommitResult(List<CommitItem> results, int created, int skipped, int failed,
                               String rule, String example, String expiresAt) {}

    // ---------------------------------------------------------------- Read

    private final StudentManagementRepository students;
    private final AccountEmailService accountEmails;
    private final PasswordEncoder encoder;
    private final RequiredHoursService requiredHours;
    private final AccountEvents events;
    private final TransactionTemplate tx;
    @PersistenceContext private EntityManager em;

    public StudentImportService(StudentManagementRepository students, AccountEmailService accountEmails,
                                PasswordEncoder encoder, RequiredHoursService requiredHours, AccountEvents events,
                                PlatformTransactionManager transactionManager) {
        this.students = students;
        this.accountEmails = accountEmails;
        this.encoder = encoder;
        this.requiredHours = requiredHours;
        this.events = events;
        this.tx = new TransactionTemplate(transactionManager);
    }

    /** Binabasa ang file (unang sheet lang, mga value lang; walang formula na pinapatakbo) */
    public ReadResult read(String fileName, byte[] bytes) {
        String name = fileName == null ? "" : fileName.trim();
        String lower = name.toLowerCase(Locale.ROOT);
        if (bytes == null || bytes.length == 0) throw ActionException.bad("The file is empty.");
        if (bytes.length > MAX_BYTES) {
            throw ActionException.bad(String.format(Locale.ROOT, "This file is %.1f MB. The limit is 2 MB. Save it as "
                    + ".xlsx or .csv with only the student columns.", bytes.length / (1024.0 * 1024.0)));
        }
        List<List<String>> table;
        String sheetName = null;
        boolean ansi = false;
        if (lower.endsWith(".xlsx")) {
            try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
                Sheet sheet = wb.getSheetAt(0);
                sheetName = sheet.getSheetName();
                table = readSheet(sheet);
            } catch (ActionException e) {
                throw e;
            } catch (Exception e) {
                throw ActionException.bad("We couldn't read this Excel file. Open it, save it again as .xlsx, and try again.");
            }
        } else if (lower.endsWith(".csv") || lower.endsWith(".txt")) {
            String text;
            try {
                text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
            } catch (CharacterCodingException e) {
                text = new String(bytes, Charset.forName("windows-1252"));
                ansi = true;
            }
            if (text.startsWith("﻿")) text = text.substring(1);
            table = parseCsv(text);
        } else if (lower.endsWith(".xls")) {
            throw ActionException.bad("Old Excel files (.xls) aren't supported. Open it in Excel and save it as .xlsx.");
        } else {
            throw ActionException.bad("Choose an Excel (.xlsx) or CSV (.csv) file.");
        }

        // Ang unang row na may laman ang header; ang mga row na walang laman ay nilalaktawan
        int headerAt = -1;
        for (int i = 0; i < table.size(); i++) {
            if (!blankRow(table.get(i))) { headerAt = i; break; }
        }
        if (headerAt < 0) throw ActionException.bad("The file has no rows.");
        List<String> headers = trimCells(table.get(headerAt));
        if (headers.size() > MAX_COLS) {
            throw ActionException.bad("This file has " + headers.size() + " columns. The limit is " + MAX_COLS
                    + ". Keep only the student columns.");
        }
        List<ReadRow> rows = new ArrayList<>();
        for (int i = headerAt + 1; i < table.size(); i++) {
            List<String> cells = trimCells(table.get(i));
            if (blankRow(cells)) continue;
            while (cells.size() < headers.size()) cells.add("");
            if (cells.size() > headers.size()) cells = new ArrayList<>(cells.subList(0, headers.size()));
            rows.add(new ReadRow(i + 1, cells));
        }
        if (rows.isEmpty()) throw ActionException.bad("The file has a header row but no students.");
        if (rows.size() > MAX_ROWS) {
            throw ActionException.bad("This file has " + rows.size() + " student rows. The limit is " + MAX_ROWS
                    + " per file. Split it into two files.");
        }

        Map<String, Integer> mapping = new LinkedHashMap<>();
        List<String> unmatched = new ArrayList<>();
        for (int c = 0; c < headers.size(); c++) {
            String key = headerKey(headers.get(c));
            String field = SYNONYMS.get(key);
            if (field != null) {
                if (!mapping.containsKey(field)) mapping.put(field, c);
            } else if (!IGNORED.contains(key)) {
                unmatched.add(headers.get(c));
            }
        }
        boolean needsMapping = !mapping.keySet().containsAll(REQUIRED);
        return new ReadResult(name, sheetName, headers, rows, mapping, unmatched, needsMapping, ansi,
                ansi ? ANSI_WARNING : null);
    }

    private static List<List<String>> readSheet(Sheet sheet) {
        DataFormatter fmt = new DataFormatter(Locale.US);
        List<List<String>> out = new ArrayList<>();
        int count = 0;
        for (Row r : sheet) {
            // Hangganan para sa file na may libu-libong walang-lamang row na naka-format
            if (++count > MAX_ROWS * 4 + 50) break;
            List<String> cells = new ArrayList<>();
            int last = Math.min(Math.max(r.getLastCellNum(), 0), MAX_COLS + 1);
            for (int c = 0; c < last; c++) {
                Cell cell = r.getCell(c);
                if (cell == null) { cells.add(""); continue; }
                String v;
                if (cell.getCellType() == CellType.FORMULA) {
                    // Hindi pinapatakbo ang formula: ang naka-save na resulta lang
                    v = switch (cell.getCachedFormulaResultType()) {
                        case STRING -> cell.getStringCellValue();
                        case NUMERIC -> fmt.formatRawCellContents(cell.getNumericCellValue(), -1, "General");
                        case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
                        default -> "";
                    };
                } else {
                    v = fmt.formatCellValue(cell);
                }
                cells.add(v);
            }
            while (out.size() < r.getRowNum()) out.add(new ArrayList<>());
            out.add(cells);
        }
        return out;
    }

    /** Maliit na CSV parser: quotes, "" sa loob ng quotes, comma o semicolon (Excel sa ibang bansa) */
    static List<List<String>> parseCsv(String text) {
        char sep = ',';
        int nl = text.indexOf('\n');
        String first = nl < 0 ? text : text.substring(0, nl);
        if (first.chars().filter(ch -> ch == ';').count() > first.chars().filter(ch -> ch == ',').count()) sep = ';';
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') { cur.append('"'); i++; }
                    else quoted = false;
                } else cur.append(ch);
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == sep) {
                row.add(cur.toString());
                cur.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cur.toString());
                cur.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else cur.append(ch);
        }
        if (cur.length() > 0 || !row.isEmpty()) {
            row.add(cur.toString());
            rows.add(row);
        }
        return rows;
    }

    private static List<String> trimCells(List<String> cells) {
        List<String> out = new ArrayList<>(cells.size());
        for (String c : cells) {
            String v = c == null ? "" : c.replace(' ', ' ').trim();
            out.add(v.length() > MAX_CELL ? v.substring(0, MAX_CELL) : v);
        }
        return out;
    }

    private static boolean blankRow(List<String> cells) {
        for (String c : cells) if (c != null && !c.isBlank()) return false;
        return true;
    }

    // ---------------------------------------------------------------- Check

    /** Ang code ng program ng coordinator (BSIT), para sa mga walang Course code */
    public static String defaultCourse(Coordinator c) {
        Program p = c.getProgram();
        if (p == null) return null;
        String abbr = p.getAbbreviation();
        return abbr == null || abbr.isBlank() ? null : abbr.trim().toUpperCase(Locale.ROOT);
    }

    private static String clean(String v) {
        return v == null ? "" : v.replace(' ', ' ').trim().replaceAll("\\s+", " ");
    }

    /** Isang row na nasuri: ang mga value na ise-save at ang mga mensahe */
    private record Checked(ImportRow source, Map<String, String> values, List<Message> messages) {
        boolean hasError() {
            return messages.stream().anyMatch(m -> "ERROR".equals(m.level()));
        }

        String status() {
            if (hasError()) return "ERROR";
            return messages.isEmpty() ? "OK" : "WARNING";
        }
    }

    /** Ang Subject code ng unang hakbang: kailangan, parehong tuntunin ng Students page */
    private static String classSubjectCode(String raw) {
        String v = StudentProfileService.validSubjectCode(raw);
        if (v == null) throw ActionException.bad(SUBJECT_REQUIRED);
        return v;
    }

    public CheckResult check(Coordinator coordinator, CheckRequest r) {
        if (r == null || r.semesterId() == null) throw ActionException.bad("Choose a semester first.");
        String subject = classSubjectCode(r.subjectCode());
        List<ImportRow> rows = r.rows() == null ? List.of() : r.rows();
        if (rows.size() > MAX_ROWS) throw ActionException.bad("You can check up to " + MAX_ROWS + " rows at a time.");
        List<Checked> checked = checkAll(rows, r.semesterId(), Boolean.TRUE.equals(r.ansi()), defaultCourse(coordinator),
                subject);
        List<CheckedRow> out = new ArrayList<>();
        int ok = 0, warn = 0, err = 0;
        for (Checked c : checked) {
            String st = c.status();
            if ("OK".equals(st)) ok++;
            else if ("WARNING".equals(st)) warn++;
            else err++;
            out.add(new CheckedRow(line(c.source()), c.values(), st, c.messages()));
        }
        return new CheckResult(out, new Counts(ok, warn, err), defaultCourse(coordinator));
    }

    private static int line(ImportRow r) {
        return r.line() == null ? 0 : r.line();
    }

    /** Lahat ng row nang sabay (para sa mga dobleng ID at email sa loob ng file) */
    private List<Checked> checkAll(List<ImportRow> rows, Long semesterId, boolean ansi, String defaultCourse,
                                   String subject) {
        Set<String> inSemester = new HashSet<>();
        for (Object n : em.createQuery("select lower(s.studentNumber) from Student s where s.semester.id = :sem")
                .setParameter("sem", semesterId).getResultList()) {
            if (n != null) inSemester.add(n.toString());
        }
        Map<String, List<Integer>> idLines = new HashMap<>();
        Map<String, List<Integer>> emailLines = new HashMap<>();
        for (ImportRow row : rows) {
            String id = clean(row.studentNumber()).toLowerCase(Locale.ROOT);
            if (!id.isEmpty()) idLines.computeIfAbsent(id, k -> new ArrayList<>()).add(line(row));
            String email = clean(row.email()).toLowerCase(Locale.ROOT);
            if (!email.isEmpty()) emailLines.computeIfAbsent(email, k -> new ArrayList<>()).add(line(row));
        }
        Map<String, Boolean> emailInUse = new HashMap<>();
        List<Checked> out = new ArrayList<>();
        for (ImportRow row : rows) {
            out.add(checkOne(row, inSemester, idLines, emailLines, emailInUse, ansi, defaultCourse, subject));
        }
        return out;
    }

    private Checked checkOne(ImportRow row, Set<String> inSemester, Map<String, List<Integer>> idLines,
                             Map<String, List<Integer>> emailLines, Map<String, Boolean> emailInUse, boolean ansi,
                             String defaultCourse, String subject) {
        List<Message> m = new ArrayList<>();
        Map<String, String> v = new LinkedHashMap<>();

        String id = clean(row.studentNumber());
        if (id.isEmpty()) m.add(err("studentNumber", "Student ID is missing."));
        else if (!ID.matcher(id).matches()) {
            m.add(err("studentNumber", id.length() > 50 ? "Student ID is too long (max 50 characters)."
                    : "Student ID can only have letters, numbers, - and /."));
        } else {
            List<Integer> same = idLines.getOrDefault(id.toLowerCase(Locale.ROOT), List.of());
            Integer other = same.stream().filter(l -> l != line(row)).findFirst().orElse(null);
            if (other != null) m.add(err("studentNumber", "This Student ID appears again in row " + other + "."));
            else if (inSemester.contains(id.toLowerCase(Locale.ROOT))) {
                m.add(err("studentNumber", "Student ID " + id + " is already in this semester."));
            }
        }
        v.put("studentNumber", id);

        String last = clean(row.lastname());
        String first = clean(row.firstname());
        name(m, "lastname", "Last name", last);
        name(m, "firstname", "First name", first);
        v.put("lastname", last);
        v.put("firstname", first);

        String mi = clean(row.middleName()).replace(".", "").trim();
        if (!mi.isEmpty()) {
            if (mi.length() > 2 || mi.contains(" ")) {
                String initial = mi.substring(0, 1).toUpperCase(Locale.ROOT);
                m.add(warn("middleName", "Middle name shortened to the initial '" + initial + "'."));
                mi = initial;
            } else {
                mi = mi.toUpperCase(Locale.ROOT);
            }
        }
        v.put("middleInitial", mi.isEmpty() ? null : mi);

        String g = clean(row.gender()).toLowerCase(Locale.ROOT);
        String gender = null;
        if (g.isEmpty()) m.add(err("gender", "Sex at birth is missing."));
        else if (g.equals("male") || g.equals("m")) gender = "Male";
        else if (g.equals("female") || g.equals("f")) gender = "Female";
        else m.add(err("gender", "Sex at birth must be Male or Female."));
        v.put("gender", gender);

        // Course code: blangko = code ng program ng coordinator (tahimik); malalaking titik ang nasa file
        String course = null;
        try {
            course = StudentProfileService.validCourse(row.course());
        } catch (ActionException e) {
            m.add(err("course", e.getMessage()));
        }
        if (course == null && clean(row.course()).isEmpty()) {
            course = defaultCourse;
            if (course == null) m.add(err("course", "Course is missing, and your program has no code to use."));
        }
        v.put("course", course);

        // Subject code: ang nasa row kapag mayroon; blangko = ang Subject code ng unang hakbang
        String subjectCode = subject;
        if (!clean(row.subjectCode()).isEmpty()) {
            try {
                subjectCode = StudentProfileService.validSubjectCode(row.subjectCode());
            } catch (ActionException e) {
                m.add(err("subjectCode", e.getMessage()));
            }
        }
        v.put("subjectCode", subjectCode);

        String yr = clean(row.year());
        String year = null;
        if (!yr.isEmpty()) {
            String digit = yr.replaceAll("[^0-9]", "");
            if (digit.length() == 1 && "12345".contains(digit)) {
                year = switch (digit) {
                    case "1" -> "1st Year";
                    case "2" -> "2nd Year";
                    case "3" -> "3rd Year";
                    case "4" -> "4th Year";
                    default -> "5th Year";
                };
            } else m.add(err("year", "Year must be 1st to 5th Year."));
        }
        v.put("year", year);

        String email = clean(row.email()).toLowerCase(Locale.ROOT);
        if (!email.isEmpty()) {
            if (email.length() > 255 || !EMAIL.matcher(email).matches()) {
                m.add(err("email", "Email doesn't look right (example: juan@gmail.com)."));
            } else {
                Integer other = emailLines.getOrDefault(email, List.of()).stream()
                        .filter(l -> l != line(row)).findFirst().orElse(null);
                if (other != null) m.add(err("email", "This email appears again in row " + other + "."));
                else if (emailInUse.computeIfAbsent(email, e -> accountEmails.inUse(e, AccountEmailService.Exclude.NONE))) {
                    m.add(err("email", "This email is already used by another account."));
                }
            }
        }
        v.put("email", email.isEmpty() ? null : email);

        // Batch 16: puwedeng higit sa isang numero (hinihiwalay ng /, comma o ;); ang una ang pangunahin
        List<String> numbers = ContactNumbers.split(row.contact());
        if (numbers.size() > ContactNumbers.MAX) {
            m.add(warn("contact", ContactNumbers.KEPT_FIRST));
            numbers = new ArrayList<>(numbers.subList(0, ContactNumbers.MAX));
        }
        List<String> kept = List.of();
        try {
            kept = ContactNumbers.clean(numbers, ContactNumbers.MAX);
            for (String n : kept) {
                if (!PH_MOBILE.matcher(n.replaceAll("[\\s\\-()]", "")).matches()) {
                    m.add(warn("contact", "Contact number " + n + " looks unusual; check it."));
                }
            }
        } catch (ActionException e) {
            m.add(err("contact", e.getMessage()));
        }
        v.put("contact", kept.isEmpty() ? null : String.join(ContactNumbers.SEPARATOR, kept));

        if (ansi && (NON_ASCII_LETTER.matcher(last).matches() || NON_ASCII_LETTER.matcher(first).matches())) {
            m.add(warn("lastname", "Check the spelling of ñ/accents."));
        }
        return new Checked(row, v, m);
    }

    private static void name(List<Message> m, String field, String label, String value) {
        if (value.isEmpty()) m.add(err(field, label + " is missing."));
        else if (value.length() > 100) m.add(err(field, label + " is too long (max 100 characters)."));
        else if (!DefaultPassword.hasLetter(value)) m.add(err(field, label + " must contain at least one letter."));
    }

    private static Message err(String field, String text) {
        return new Message(field, "ERROR", text);
    }

    private static Message warn(String field, String text) {
        return new Message(field, "WARNING", text);
    }

    // ---------------------------------------------------------------- Commit

    /**
     * Hanggang CHUNK na row; bawat isa ay sariling transaction. Laging sinusuri ulit (hindi pinagkakatiwalaan ang
     * preview). Ang sobra sa CHUNK ay FAILED "Not processed", hindi tahimik na nilalaktawan.
     */
    public CommitResult commit(Coordinator coordinator, CommitRequest r) {
        if (r == null || r.semesterId() == null) throw ActionException.bad("Choose a semester first.");
        if (!Boolean.TRUE.equals(r.attested())) {
            throw ActionException.bad("Confirm that the list comes from official school records.");
        }
        if (em.find(Semester.class, r.semesterId()) == null) throw ActionException.bad("Choose a semester first.");
        String importId = r.importId() == null || r.importId().isBlank() ? UUID.randomUUID().toString()
                : r.importId().trim().replaceAll("[^A-Za-z0-9\\-]", "");
        if (importId.length() > 36) importId = importId.substring(0, 36);
        if (importId.isEmpty()) importId = UUID.randomUUID().toString();
        List<ImportRow> rows = r.rows() == null ? List.of() : r.rows();
        boolean ansi = Boolean.TRUE.equals(r.ansi());

        String subject = classSubjectCode(r.subjectCode());
        List<ImportRow> now = rows.size() > CHUNK ? rows.subList(0, CHUNK) : rows;
        List<Checked> checked = checkAll(now, r.semesterId(), ansi, defaultCourse(coordinator), subject);
        List<CommitItem> results = new ArrayList<>();
        int created = 0, skipped = 0, failed = 0;
        LocalDateTime expires = LocalDateTime.now().plusDays(VALID_DAYS);
        for (Checked c : checked) {
            String name = clean(c.source().lastname()) + ", " + clean(c.source().firstname());
            String number = clean(c.source().studentNumber());
            String course = c.values().get("course");
            String subjectCode = c.values().get("subjectCode");
            Message firstError = c.messages().stream().filter(x -> "ERROR".equals(x.level())).findFirst().orElse(null);
            if (firstError != null) {
                boolean already = firstError.text().endsWith("is already in this semester.")
                        && alreadyImported(number, r.semesterId(), importId);
                if (already) {
                    skipped++;
                    results.add(new CommitItem(line(c.source()), number, name, course, subjectCode, "SKIPPED", null,
                            "Already imported."));
                } else {
                    failed++;
                    results.add(new CommitItem(line(c.source()), number, name, course, subjectCode, "FAILED", null,
                            firstError.text()));
                }
                continue;
            }
            try {
                final String iid = importId;
                Long id = tx.execute(status -> create(coordinator, r.semesterId(), c.values(), iid, expires));
                created++;
                results.add(new CommitItem(line(c.source()), number, name, course, subjectCode, "CREATED", id, null));
            } catch (RuntimeException e) {
                failed++;
                results.add(new CommitItem(line(c.source()), number, name, course, subjectCode, "FAILED", null,
                        "Couldn't save this row. Check it and try again."));
            }
        }
        for (int i = CHUNK; i < rows.size(); i++) {
            ImportRow x = rows.get(i);
            failed++;
            results.add(new CommitItem(line(x), clean(x.studentNumber()),
                    clean(x.lastname()) + ", " + clean(x.firstname()), null, null, "FAILED", null,
                    "Not processed (max " + CHUNK + " per request)."));
        }
        return new CommitResult(results, created, skipped, failed, DefaultPassword.RULE,
                DefaultPassword.of("2021-00123", "Juan", "Dela Cruz"), expires.toLocalDate().toString());
    }

    /** Na-import na ito sa parehong import (inulit ang chunk dahil naputol ang koneksyon) */
    private boolean alreadyImported(String number, Long semesterId, String importId) {
        Long n = em.createQuery("select count(s) from Student s where lower(s.studentNumber) = lower(:n) "
                        + "and s.semester.id = :sem and s.recordImportId = :iid", Long.class)
                .setParameter("n", number).setParameter("sem", semesterId).setParameter("iid", importId)
                .getSingleResult();
        return n != null && n > 0;
    }

    private Long create(Coordinator coordinator, Long semesterId, Map<String, String> v, String importId,
                        LocalDateTime expires) {
        // Suriin ulit sa loob ng transaction (baka may nagdagdag habang nag-i-import)
        if (students.numberExists(v.get("studentNumber"), semesterId)) {
            throw new IllegalStateException("taken");
        }
        if (v.get("email") != null && accountEmails.inUse(v.get("email"), AccountEmailService.Exclude.NONE)) {
            throw new IllegalStateException("email");
        }
        LocalDateTime now = LocalDateTime.now();
        Student s = new Student();
        s.setCoordinator(coordinator);
        s.setSemester(em.getReference(Semester.class, semesterId));
        s.setStudentNumber(v.get("studentNumber"));
        s.setLastname(v.get("lastname"));
        s.setFirstname(v.get("firstname"));
        s.setMiddleInitial(v.get("middleInitial"));
        s.setGender(v.get("gender"));
        s.setSubjectCode(v.get("course"));
        s.setOjtSubjectCode(v.get("subjectCode"));
        s.setYear(v.get("year"));
        s.setEmail(v.get("email"));
        ContactNumbers.apply(s, ContactNumbers.split(v.get("contact")));
        s.setIsArchived(false);
        s.setIsVerified(false);
        s.setAccountState(Student.IMPORTED);
        // Batch 22: ang na-import lang ang kailangang ma-verify pagkatapos ng setup
        s.setVerifyAfterSetup(true);
        s.setMustChangePassword(true);
        s.setPassword(encoder.encode(DefaultPassword.of(s)));
        s.setDefaultPasswordExpiresAt(expires);
        s.setRecordSource(Student.SOURCE_IMPORT);
        s.setRecordImportId(importId);
        s.setRecordEncodedBy(coordinator.getUser() == null ? null : coordinator.getUser().getId());
        s.setRecordEncodedAt(now);
        s.setRecordAttestedAt(now);
        requiredHours.applyProgramDefault(s);
        students.save(s);
        events.byCoordinator(s, StudentAccountEvent.IMPORTED, coordinator, null, importId);
        return s.getId();
    }
}
