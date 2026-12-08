package com.iodev.practicum.service;

import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.*;

/**
 * Batch 24: para sa mga test na kailangang mag-commit (hal. ang bantay ng naka-archive na semester ay gumagana sa
 * flush ng totoong commit). Binubura LANG ang mga row ng mga id na ginawa ng test: ang mga semester, coordinator,
 * user, program, college at director nito, at ang lahat ng nakakabit sa kanila. Nasa iisang connection na walang
 * foreign key check, kaya walang pakialam ang pagkakasunod-sunod.
 */
final class TestPurge {

    private TestPurge() {}

    static void purge(JdbcTemplate jdbc, Collection<Long> semesters, Collection<Long> coordinators,
                      Collection<Long> users, Long program, Long college, Long director) {
        jdbc.execute((Connection con) -> {
            try (Statement st = con.createStatement()) {
                st.execute("SET FOREIGN_KEY_CHECKS = 0");
                try {
                    Map<String, Set<Long>> ids = new LinkedHashMap<>();
                    ids.put("semester_id", new HashSet<>(semesters));
                    ids.put("coordinator_id", new HashSet<>(coordinators));
                    Set<Long> students = ids(con, "select id from students where semester_id in (%s) or coordinator_id in (%s)",
                            semesters, coordinators);
                    ids.put("student_id", students);
                    Set<Long> companies = ids(con, "select id from companies where semester_id in (%s) or coordinator_id in (%s)",
                            semesters, coordinators);
                    ids.put("company_id", companies);
                    ids.put("department_id", ids(con, "select id from departments where company_id in (%s)", companies));
                    Set<Long> reqs = ids(con, "select id from document_requirements where semester_id in (%s) or coordinator_id in (%s)",
                            semesters, coordinators);
                    ids.put("document_requirement_id", reqs);
                    ids.put("requirement_id", reqs);
                    Set<Long> evals = ids(con, "select id from evaluations where semester_id in (%s) or coordinator_id in (%s)",
                            semesters, coordinators);
                    ids.put("evaluation_id", evals);
                    ids.put("evaluation_criteria_id", ids(con, "select id from evaluation_criteria where evaluation_id in (%s)", evals));
                    ids.put("signed_evaluation_id", ids(con, "select id from signed_evaluations where evaluation_id in (%s)", evals));
                    ids.put("monthly_dtr_id", ids(con, "select id from monthly_dtrs where semester_id in (%s)", semesters));
                    ids.put("monthly_weekly_report_id", ids(con, "select id from monthly_weekly_reports where semester_id in (%s)", semesters));
                    ids.put("announcement_id", ids(con, "select id from announcements where semester_id in (%s)", semesters));
                    ids.put("link_id", ids(con, "select id from enrollment_links where semester_id in (%s)", semesters));

                    for (Map.Entry<String, Set<Long>> e : ids.entrySet()) {
                        if (e.getValue().isEmpty()) continue;
                        for (String table : tablesWith(con, e.getKey())) {
                            exec(con, "delete from `" + table + "` where `" + e.getKey() + "` in (" + list(e.getValue()) + ")");
                        }
                    }
                    if (!students.isEmpty()) {
                        String s = list(students);
                        exec(con, "delete from private_document_messages where sender_id in (" + s + ") or receiver_id in (" + s + ")");
                        exec(con, "delete from email_tokens where subject_type = 'STUDENT' and subject_id in (" + s + ")");
                        exec(con, "delete from students where id in (" + s + ")");
                    }
                    deleteIds(con, "companies", companies);
                    deleteIds(con, "departments", ids.get("department_id"));
                    deleteIds(con, "document_requirements", reqs);
                    deleteIds(con, "evaluations", evals);
                    deleteIds(con, "evaluation_criteria", ids.get("evaluation_criteria_id"));
                    deleteIds(con, "signed_evaluations", ids.get("signed_evaluation_id"));
                    deleteIds(con, "monthly_dtrs", ids.get("monthly_dtr_id"));
                    deleteIds(con, "monthly_weekly_reports", ids.get("monthly_weekly_report_id"));
                    deleteIds(con, "announcements", ids.get("announcement_id"));
                    deleteIds(con, "enrollment_links", ids.get("link_id"));
                    deleteIds(con, "semesters", new HashSet<>(semesters));
                    deleteIds(con, "coordinators", new HashSet<>(coordinators));
                    if (!users.isEmpty()) {
                        exec(con, "delete from email_tokens where subject_type = 'USER' and subject_id in (" + list(users) + ")");
                    }
                    deleteIds(con, "users", new HashSet<>(users));
                    if (program != null) exec(con, "delete from programs where id = " + program);
                    if (college != null) exec(con, "delete from colleges where id = " + college);
                    if (director != null) exec(con, "delete from directors where id = " + director);
                } finally {
                    st.execute("SET FOREIGN_KEY_CHECKS = 1");
                }
            }
            return null;
        });
    }

    private static Set<Long> ids(Connection con, String sql, Collection<?>... in) throws java.sql.SQLException {
        Object[] lists = Arrays.stream(in).map(c -> c.isEmpty() ? "-1" : list(c)).toArray();
        Set<Long> out = new HashSet<>();
        try (PreparedStatement ps = con.prepareStatement(String.format(sql, lists)); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.add(rs.getLong(1));
        }
        return out;
    }

    private static List<String> tablesWith(Connection con, String column) throws java.sql.SQLException {
        List<String> out = new ArrayList<>();
        try (PreparedStatement ps = con.prepareStatement("select table_name from information_schema.columns "
                + "where table_schema = database() and column_name = ?")) {
            ps.setString(1, column);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(rs.getString(1));
            }
        }
        return out;
    }

    private static void deleteIds(Connection con, String table, Set<Long> ids) throws java.sql.SQLException {
        if (ids != null && !ids.isEmpty()) exec(con, "delete from " + table + " where id in (" + list(ids) + ")");
    }

    private static void exec(Connection con, String sql) throws java.sql.SQLException {
        try (Statement s = con.createStatement()) {
            s.executeUpdate(sql);
        }
    }

    private static String list(Collection<?> ids) {
        StringBuilder b = new StringBuilder();
        for (Object id : ids) {
            if (b.length() > 0) b.append(',');
            b.append(((Number) id).longValue());
        }
        return b.toString();
    }
}
