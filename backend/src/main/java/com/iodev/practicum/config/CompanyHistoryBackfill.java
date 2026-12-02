package com.iodev.practicum.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sa pag-start: inaayos ang kasaysayan ng company ng mga umiiral na student (idempotent, ligtas ulitin).
 * 1. Nilalagyan ng pangalan ng company/department ang lumang row na wala pa nito.
 * 2. Ang bukas na row ng ibang department (naiwan ng "Accept & deploy" na dating hindi nagtatala) ay isinasara
 *    sa petsa ng deploy kapag alam; kapag hindi alam, sa simula mismo nito (walang inimbentong petsa).
 * 3. Ang student na may department pero walang row para rito ay binibigyan ng isa: simula = deployed_at kapag
 *    alam; kung hindi, ang petsa ng pagkagawa ng student at may tandang "hindi alam ang simula" (start_estimated).
 *    Kapag Completed, sarado ito sa completed_date.
 * 4. (Batch 11) Ang kasalukuyang panahon (bukas na row ng kasalukuyang department) na wala pang petsa ng training
 *    ay kinokopyahan ng start/end ng student.
 * Kapag pumalya, itatala lang at uulitin sa susunod na start.
 */
@Component
public class CompanyHistoryBackfill implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CompanyHistoryBackfill.class);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public CompanyHistoryBackfill(JdbcTemplate jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            int[] n = tx.execute(status -> backfill());
            if (n != null && (n[0] + n[1] + n[2] + n[3]) > 0) {
                log.info("Company history backfill: {} names filled, {} stale rows closed, {} rows created, "
                        + "{} training dates copied.", n[0], n[1], n[2], n[3]);
            }
        } catch (RuntimeException e) {
            log.error("Company history backfill failed. Will retry on the next start.", e);
        }
    }

    public int[] backfill() {
        int names = jdbc.update("UPDATE student_department_history h JOIN departments d ON d.id = h.department_id "
                + "JOIN companies c ON c.id = d.company_id SET h.company_name = c.name, h.department_name = d.name "
                + "WHERE h.company_name IS NULL");

        int closed = jdbc.update("UPDATE student_department_history h JOIN students s ON s.id = h.student_id "
                + "SET h.ended_at = GREATEST(h.started_at, COALESCE(s.deployed_at, h.started_at)), "
                + "h.end_reason = 'transferred' "
                + "WHERE h.ended_at IS NULL AND s.department_id IS NOT NULL AND h.department_id <> s.department_id");

        int created = jdbc.update("INSERT INTO student_department_history (student_id, department_id, type, started_at, "
                + "ended_at, end_reason, company_name, department_name, source, start_estimated, created_at, updated_at) "
                + "SELECT s.id, s.department_id, "
                + "CASE WHEN EXISTS (SELECT 1 FROM student_department_history p WHERE p.student_id = s.id) "
                + "THEN 'transferred' ELSE 'initial' END, "
                + "COALESCE(s.deployed_at, s.created_at, NOW()), "
                + "CASE WHEN LOWER(TRIM(COALESCE(s.status, ''))) = 'completed' AND s.completed_date REGEXP '^[0-9]{4}-[0-9]{2}-[0-9]{2}' "
                + "THEN GREATEST(COALESCE(s.deployed_at, s.created_at, NOW()), STR_TO_DATE(LEFT(s.completed_date, 10), '%Y-%m-%d')) END, "
                + "CASE WHEN LOWER(TRIM(COALESCE(s.status, ''))) = 'completed' AND s.completed_date REGEXP '^[0-9]{4}-[0-9]{2}-[0-9]{2}' "
                + "THEN 'completed' END, "
                + "c.name, d.name, 'backfill', CASE WHEN s.deployed_at IS NULL THEN 1 ELSE 0 END, NOW(), NOW() "
                + "FROM students s JOIN departments d ON d.id = s.department_id JOIN companies c ON c.id = d.company_id "
                + "WHERE NOT EXISTS (SELECT 1 FROM student_department_history h "
                + "WHERE h.student_id = s.id AND h.department_id = s.department_id)");
        int dates = jdbc.update("UPDATE student_department_history h JOIN students s ON s.id = h.student_id "
                + "SET h.training_start = CASE WHEN s.start_training_date REGEXP '^[0-9]{4}-[0-9]{2}-[0-9]{2}' "
                + "THEN STR_TO_DATE(LEFT(s.start_training_date, 10), '%Y-%m-%d') END, "
                + "h.training_end = s.end_training_date "
                + "WHERE h.ended_at IS NULL AND h.department_id = s.department_id "
                + "AND h.training_start IS NULL AND h.training_end IS NULL "
                + "AND (s.start_training_date REGEXP '^[0-9]{4}-[0-9]{2}-[0-9]{2}' OR s.end_training_date IS NOT NULL)");
        return new int[]{names, closed, created, dates};
    }
}
