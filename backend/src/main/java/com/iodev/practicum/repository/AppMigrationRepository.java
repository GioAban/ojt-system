package com.iodev.practicum.repository;

import com.iodev.practicum.model.AppMigration;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppMigrationRepository extends JpaRepository<AppMigration, String> {
}
