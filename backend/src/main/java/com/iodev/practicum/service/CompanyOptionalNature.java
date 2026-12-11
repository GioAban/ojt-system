package com.iodev.practicum.service;

import com.iodev.practicum.model.AppMigration;
import com.iodev.practicum.repository.AppMigrationRepository;
import org.springframework.stereotype.Service;

/**
 * Batch 35: opsyonal na ang nature ng company, kaya dapat NULL-able ang companies.nature_id. Sa local at sa code ay
 * NULL-able na ito (hindi kailanman naging nullable = false), kaya karaniwan ay "already NULL" lang ang itatala.
 * Bantay ito kung iba ang live: gaya ng Batch 28 (CompanyOptionalContacts.relax): binabasa muna ang column, pareho
 * ang uri, ang NULL lang ang nagbabago, at naiiwan ang foreign key. Isang beses lang (app_migrations).
 */
@Service
public class CompanyOptionalNature {

    public static final String MIGRATION = "b35-company-optional-nature";

    private final CompanyOptionalContacts relaxer;
    private final AppMigrationRepository migrations;

    public CompanyOptionalNature(CompanyOptionalContacts relaxer, AppMigrationRepository migrations) {
        this.relaxer = relaxer;
        this.migrations = migrations;
    }

    /** null kapag nagawa na dati; kung hindi, ang buod (hal. "nature_id: already NULL") */
    public String runOnce() {
        if (migrations.existsById(MIGRATION)) return null;
        String detail = "nature_id: " + relaxer.relax("companies", "nature_id");
        migrations.save(new AppMigration(MIGRATION, detail));
        return detail;
    }
}
