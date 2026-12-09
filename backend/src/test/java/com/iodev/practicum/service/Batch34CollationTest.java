package com.iodev.practicum.service;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 34: sa live, utf8mb4_unicode_ci ang student_registrations at email_tokens pero utf8mb4_0900_ai_ci ang students,
 * kaya pumalya ang EmailEvidence.SQL (error 1267). Pareho ang collation ng lahat sa local, kaya ginagaya rito ang live
 * sa isang hiwalay na schema (b34_collation) na binubura sa dulo: hindi kailanman ginagalaw ang mga table ng practicum.
 * Ang mismong EmailEvidence.SQL ang pinapatakbo, sa isang sariling connection na naka-catalog sa schema na iyon.
 */
@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class Batch34CollationTest {

    private static final String SCHEMA = "b34_collation";
    private static final String UNICODE = "utf8mb4_unicode_ci";
    private static final String AI = "utf8mb4_0900_ai_ci";

    private static final LocalDateTime CREATED = LocalDateTime.of(2026, 6, 1, 8, 0, 0);
    private static final LocalDateTime REGISTERED = LocalDateTime.of(2026, 6, 2, 9, 30, 0);
    private static final LocalDateTime ALREADY = LocalDateTime.of(2026, 7, 3, 10, 15, 0);
    private static final LocalDateTime USED = LocalDateTime.of(2026, 7, 4, 11, 0, 0);

    // Mga student (id): ang inaasahang email_verified_at pagkatapos ng backfill
    private static final long TYPED = 1, LINK = 2, MANUAL = 3, GOOGLE_REG = 4, GOOGLE_SUB = 5, TOKEN = 6,
            TOKEN_UNUSED = 7, TOKEN_OTHER = 8, REG_OTHER = 9, ALREADY_SET = 10, REG_PENDING = 11, BLANK = 12;

    @Autowired private DataSource dataSource;

    @BeforeAll
    void createSchema() throws SQLException {
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
            st.execute("DROP DATABASE IF EXISTS " + SCHEMA);
            st.execute("CREATE DATABASE " + SCHEMA + " CHARACTER SET utf8mb4 COLLATE " + AI);
        }
    }

    @AfterAll
    void dropSchema() throws SQLException {
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
            st.execute("DROP DATABASE IF EXISTS " + SCHEMA);
        }
    }

    @Test
    void theOldComparisonFailsLikeLive() throws SQLException {
        String old = EmailEvidence.SQL.replace(EmailEvidence.EMAIL_COLLATION, "");
        assertTrue(old.contains("LOWER(TRIM(r.email)) = LOWER(TRIM(s.email))"), "the Batch 16 comparison, without COLLATE");
        SQLException e = assertThrows(SQLException.class, () -> run(AI, UNICODE, old));
        assertEquals(1267, e.getErrorCode(), e.getMessage());
        assertTrue(e.getMessage().contains("Illegal mix of collations"), e.getMessage());
    }

    @Test
    void liveSplit() throws SQLException {
        assertConfirmedAsBefore(run(AI, UNICODE, EmailEvidence.SQL));
    }

    @Test
    void reversedSplit() throws SQLException {
        assertConfirmedAsBefore(run(UNICODE, AI, EmailEvidence.SQL));
    }

    @Test
    void sameCollation() throws SQLException {
        assertConfirmedAsBefore(run(AI, AI, EmailEvidence.SQL));
    }

    private record Result(int updated, Map<Long, LocalDateTime> verifiedAt) {}

    private void assertConfirmedAsBefore(Result r) {
        Map<Long, LocalDateTime> v = r.verifiedAt();
        assertEquals(4, r.updated(), "link, Google registration, Google linked, email change");
        assertEquals(REGISTERED, v.get(LINK), "opened the link; email differs only in case and spaces");
        assertEquals(REGISTERED, v.get(GOOGLE_REG));
        assertEquals(CREATED, v.get(GOOGLE_SUB), "no registered_at: created_at");
        assertEquals(REGISTERED, v.get(TOKEN), "used change-email link to the current email");
        assertEquals(ALREADY, v.get(ALREADY_SET), "an existing value is never changed");
        for (long id : new long[] {TYPED, MANUAL, TOKEN_UNUSED, TOKEN_OTHER, REG_OTHER, REG_PENDING, BLANK}) {
            assertNull(v.get(id), "no evidence for student " + id);
        }
    }

    /** Ginagawa ang 3 table (students sa isang collation, ang dalawa pa sa isa), nilalagyan, at pinapatakbo ang sql */
    private Result run(String studentsCollation, String othersCollation, String sql) throws SQLException {
        try (Connection c = dataSource.getConnection()) {
            String home = c.getCatalog();
            c.setCatalog(SCHEMA);
            try (Statement st = c.createStatement()) {
                st.execute("DROP TABLE IF EXISTS students, student_registrations, email_tokens");
                // Parehong uri ng column gaya sa totoong table (ang mga column lang na gamit ng SQL)
                st.execute("CREATE TABLE students (id BIGINT NOT NULL PRIMARY KEY, email VARCHAR(255) NULL, "
                        + "google_sub VARCHAR(255) NULL, email_verified_at DATETIME(6) NULL, registered_at DATETIME(6) NULL, "
                        + "created_at DATETIME(6) NULL) CHARACTER SET utf8mb4 COLLATE " + studentsCollation);
                st.execute("CREATE TABLE student_registrations (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                        + "student_id BIGINT NULL, status VARCHAR(20) NOT NULL, email VARCHAR(255) NOT NULL, "
                        + "email_verified_at DATETIME(6) NULL, manually_verified_at DATETIME(6) NULL, "
                        + "auth_provider VARCHAR(10) NOT NULL) CHARACTER SET utf8mb4 COLLATE " + othersCollation);
                st.execute("CREATE TABLE email_tokens (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                        + "subject_type VARCHAR(20) NOT NULL, subject_id BIGINT NOT NULL, purpose VARCHAR(30) NOT NULL, "
                        + "email VARCHAR(255) NOT NULL, used_at DATETIME(6) NULL) CHARACTER SET utf8mb4 COLLATE " + othersCollation);
                assertCollation(c, "students", studentsCollation);
                assertCollation(c, "student_registrations", othersCollation);
                assertCollation(c, "email_tokens", othersCollation);
                seed(c);
                int n = st.executeUpdate(sql);
                Map<Long, LocalDateTime> out = new HashMap<>();
                try (ResultSet rs = st.executeQuery("SELECT id, email_verified_at FROM students")) {
                    while (rs.next()) {
                        Timestamp t = rs.getTimestamp(2);
                        out.put(rs.getLong(1), t == null ? null : t.toLocalDateTime());
                    }
                }
                return new Result(n, out);
            } finally {
                c.setCatalog(home);
            }
        }
    }

    private static void assertCollation(Connection c, String table, String expected) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT DISTINCT collation_name FROM information_schema.columns "
                + "WHERE table_schema = ? AND table_name = ? AND collation_name IS NOT NULL")) {
            ps.setString(1, SCHEMA);
            ps.setString(2, table);
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next(), table);
                assertEquals(expected, rs.getString(1), table);
                assertFalse(rs.next(), table + " has one collation");
            }
        }
    }

    private static void seed(Connection c) throws SQLException {
        student(c, TYPED, "typed@b34.test", null, null, REGISTERED);
        student(c, LINK, "ana@b34.test", null, null, REGISTERED);
        registration(c, LINK, "VERIFIED", " ANA@b34.TEST ", USED, null, "EMAIL");
        student(c, MANUAL, "manual@b34.test", null, null, REGISTERED);
        registration(c, MANUAL, "VERIFIED", "manual@b34.test", USED, USED, "EMAIL");
        student(c, GOOGLE_REG, "greg@b34.test", null, null, REGISTERED);
        registration(c, GOOGLE_REG, "VERIFIED", "greg@b34.test", null, null, "GOOGLE");
        student(c, GOOGLE_SUB, "gsub@b34.test", "google-sub-b34", null, null);
        student(c, TOKEN, "Changed@B34.test", null, null, REGISTERED);
        token(c, TOKEN, "changed@b34.test", USED);
        student(c, TOKEN_UNUSED, "unused@b34.test", null, null, REGISTERED);
        token(c, TOKEN_UNUSED, "unused@b34.test", null);
        student(c, TOKEN_OTHER, "now@b34.test", null, null, REGISTERED);
        token(c, TOKEN_OTHER, "before@b34.test", USED);
        student(c, REG_OTHER, "typed-later@b34.test", null, null, REGISTERED);
        registration(c, REG_OTHER, "VERIFIED", "registered-with@b34.test", USED, null, "EMAIL");
        student(c, ALREADY_SET, "set@b34.test", "google-sub-set", ALREADY, REGISTERED);
        student(c, REG_PENDING, "pending@b34.test", null, null, REGISTERED);
        registration(c, REG_PENDING, "PENDING", "pending@b34.test", USED, null, "EMAIL");
        student(c, BLANK, "   ", "google-sub-blank", null, REGISTERED);
    }

    private static void student(Connection c, long id, String email, String googleSub, LocalDateTime verifiedAt,
                                LocalDateTime registeredAt) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO students (id, email, google_sub, email_verified_at, "
                + "registered_at, created_at) VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setLong(1, id);
            ps.setString(2, email);
            ps.setString(3, googleSub);
            ps.setTimestamp(4, ts(verifiedAt));
            ps.setTimestamp(5, ts(registeredAt));
            ps.setTimestamp(6, ts(CREATED));
            ps.executeUpdate();
        }
    }

    private static void registration(Connection c, long studentId, String status, String email, LocalDateTime verifiedAt,
                                     LocalDateTime manuallyAt, String provider) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO student_registrations (student_id, status, email, "
                + "email_verified_at, manually_verified_at, auth_provider) VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setLong(1, studentId);
            ps.setString(2, status);
            ps.setString(3, email);
            ps.setTimestamp(4, ts(verifiedAt));
            ps.setTimestamp(5, ts(manuallyAt));
            ps.setString(6, provider);
            ps.executeUpdate();
        }
    }

    private static void token(Connection c, long studentId, String email, LocalDateTime usedAt) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO email_tokens (subject_type, subject_id, purpose, email, "
                + "used_at) VALUES ('STUDENT', ?, 'CHANGE_EMAIL', ?, ?)")) {
            ps.setLong(1, studentId);
            ps.setString(2, email);
            ps.setTimestamp(3, ts(usedAt));
            ps.executeUpdate();
        }
    }

    private static Timestamp ts(LocalDateTime t) {
        return t == null ? null : Timestamp.valueOf(t);
    }
}
