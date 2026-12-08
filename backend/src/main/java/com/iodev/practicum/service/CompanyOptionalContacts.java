package com.iodev.practicum.service;

import com.iodev.practicum.model.AppMigration;
import com.iodev.practicum.repository.AppMigrationRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Batch 28: ginagawang NULL-able ang companies.contact_number at companies.imsup_position (opsyonal na ang contact
 * number ng company at ang posisyon ng immediate supervisor). Hindi ito ginagawa ng ddl-auto=update.
 * - Isang beses lang: may tala sa app_migrations; kapag mayroon na, walang ginagawa.
 * - Binabasa muna ang column sa information_schema; kapag NULL-able na, nilalaktawan.
 * - Pareho ang uri, character set at collation; ang NULL lang ang nagbabago. Walang datos na binabago.
 * - MySQL 8.4: in place, puwede pa rin ang pagbasa at pagsulat habang ginagawa; maliit ang table.
 * Hindi transactional: ang ALTER ay may sariling commit sa MySQL.
 */
@Service
public class CompanyOptionalContacts {

    public static final String MIGRATION = "b28-company-optional-contacts";
    public static final List<String> COLUMNS = List.of("contact_number", "imsup_position");

    private static final Pattern NAME = Pattern.compile("^[a-z_][a-z0-9_]{0,63}$");
    private static final Pattern TYPE = Pattern.compile("^[a-z]+(\\([0-9]+\\))?( unsigned)?$");
    private static final Pattern WORD = Pattern.compile("^[A-Za-z0-9_]+$");

    private final JdbcTemplate jdbc;
    private final AppMigrationRepository migrations;

    public CompanyOptionalContacts(JdbcTemplate jdbc, AppMigrationRepository migrations) {
        this.jdbc = jdbc;
        this.migrations = migrations;
    }

    /** null kapag nagawa na dati; kung hindi, ang buod (hal. "contact_number: NOT NULL -> NULL; ...") */
    public String runOnce() {
        if (migrations.existsById(MIGRATION)) return null;
        List<String> parts = new ArrayList<>();
        for (String column : COLUMNS) parts.add(column + ": " + relax("companies", column));
        String detail = String.join("; ", parts);
        migrations.save(new AppMigration(MIGRATION, detail.length() > 300 ? detail.substring(0, 300) : detail));
        return detail;
    }

    /**
     * Ginagawang NULL-able ang isang column kung NOT NULL pa. Ligtas ulitin.
     * @return "NOT NULL -> NULL", "already NULL" o "missing" (wala ang column)
     */
    public String relax(String table, String column) {
        if (!NAME.matcher(table).matches() || !NAME.matcher(column).matches()) {
            throw new IllegalArgumentException("Bad table or column name");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT COLUMN_TYPE, IS_NULLABLE, CHARACTER_SET_NAME, COLLATION_NAME FROM information_schema.columns "
                        + "WHERE table_schema = DATABASE() AND table_name = ? AND column_name = ?", table, column);
        if (rows.isEmpty()) return "missing";
        Map<String, Object> c = rows.get(0);
        if ("YES".equalsIgnoreCase(String.valueOf(c.get("IS_NULLABLE")))) return "already NULL";

        String type = String.valueOf(c.get("COLUMN_TYPE")).toLowerCase();
        if (!TYPE.matcher(type).matches()) throw new IllegalStateException("Unexpected column type for " + column + ": " + type);
        StringBuilder sql = new StringBuilder("ALTER TABLE `").append(table).append("` MODIFY `").append(column).append("` ").append(type);
        Object charset = c.get("CHARACTER_SET_NAME");
        Object collation = c.get("COLLATION_NAME");
        if (charset != null && WORD.matcher(charset.toString()).matches()) sql.append(" CHARACTER SET ").append(charset);
        if (collation != null && WORD.matcher(collation.toString()).matches()) sql.append(" COLLATE ").append(collation);
        sql.append(" NULL");
        jdbc.execute(sql.toString());
        return "NOT NULL -> NULL";
    }
}
