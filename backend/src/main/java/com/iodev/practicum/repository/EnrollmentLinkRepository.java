package com.iodev.practicum.repository;

import com.iodev.practicum.model.EnrollmentLink;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Batch 16: kasaysayan na lang; isinasara ng RegistrationRetirement ang lahat ng bukas pa */
public interface EnrollmentLinkRepository extends JpaRepository<EnrollmentLink, Long> {

    @Modifying
    @Query("update EnrollmentLink l set l.open = false where l.open = true")
    int closeAll();
}
