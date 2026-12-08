package com.iodev.practicum.controller;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Batch 24: Dashboard ng director: bilang lang, lahat ng semester. Director lang (/api/director/** sa SecurityConfig).
 * Coordinators = mga account na hindi naka-archive. Students, Companies at Departments = lahat ng record sa lahat
 * ng semester, kasama ang naka-archive (ang parehong tao o company sa dalawang semester ay dalawang record).
 */
@RestController
public class DirectorSummaryController {

    public record Summary(long coordinators, long students, long companies, long departments) {}

    private final JdbcTemplate jdbc;

    public DirectorSummaryController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/director/summary")
    public Summary summary() {
        return new Summary(
                count("select count(*) from coordinators c join users u on u.id = c.user_id where coalesce(u.is_archived, 0) = 0"),
                count("select count(*) from students"),
                count("select count(*) from companies"),
                count("select count(*) from departments"));
    }

    private long count(String sql) {
        Long n = jdbc.queryForObject(sql, Long.class);
        return n == null ? 0 : n;
    }
}
