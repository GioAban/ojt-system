package com.iodev.practicum;

import com.iodev.practicum.controller.PublicClientController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 10 sa totoong database (Hibernate ddl-auto=update): ang mga bagong column, ang unique index ng
 * students.google_sub, ang bagong table, at naka-OFF ang Google kapag walang GOOGLE_CLIENT_ID.
 */
@SpringBootTest
class GoogleSchemaTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PublicClientController clientConfig;

    private List<Map<String, Object>> columns(String table, String... names) {
        return jdbc.queryForList("select column_name as name, is_nullable as nullable, column_default as def "
                + "from information_schema.columns where table_schema = database() and table_name = ? "
                + "and column_name in (" + "?,".repeat(names.length - 1) + "?)", concat(table, names));
    }

    private static Object[] concat(String first, String... rest) {
        Object[] out = new Object[rest.length + 1];
        out[0] = first;
        System.arraycopy(rest, 0, out, 1, rest.length);
        return out;
    }

    @Test
    void newColumnsAreAdditive() {
        List<Map<String, Object>> s = columns("students", "google_sub", "google_linked_at", "password_login");
        assertEquals(3, s.size(), s.toString());
        for (Map<String, Object> c : s) {
            if ("password_login".equals(c.get("name"))) {
                assertEquals("NO", c.get("nullable"));
                assertEquals("1", String.valueOf(c.get("def")));
            } else {
                assertEquals("YES", c.get("nullable"));
            }
        }
        List<Map<String, Object>> r = columns("student_registrations", "auth_provider", "google_sub");
        assertEquals(2, r.size(), r.toString());
        for (Map<String, Object> c : r) {
            if ("auth_provider".equals(c.get("name"))) {
                assertEquals("NO", c.get("nullable"));
                assertEquals("PASSWORD", String.valueOf(c.get("def")));
            }
        }
        Integer ticketTable = jdbc.queryForObject("select count(*) from information_schema.tables "
                + "where table_schema = database() and table_name = 'google_registration_tickets'", Integer.class);
        assertEquals(1, ticketTable);
    }

    @Test
    void googleSubIsUniqueOnStudents() {
        List<Integer> nonUnique = jdbc.queryForList("select non_unique from information_schema.statistics "
                + "where table_schema = database() and table_name = 'students' and index_name = 'uk_students_google_sub'",
                Integer.class);
        assertFalse(nonUnique.isEmpty(), "index exists");
        assertEquals(0, nonUnique.get(0));
    }

    @Test
    void googleIsOffWithoutClientId() {
        // Sa test at sa unang deploy: walang GOOGLE_CLIENT_ID, kaya walang Google button
        assertNull(System.getenv("GOOGLE_CLIENT_ID"));
        Map<String, Object> body = clientConfig.clientConfig().getBody();
        assertNotNull(body);
        assertTrue(body.containsKey("googleClientId"));
        assertNull(body.get("googleClientId"));
        assertEquals(true, body.get("serviceWorker"));
    }
}
