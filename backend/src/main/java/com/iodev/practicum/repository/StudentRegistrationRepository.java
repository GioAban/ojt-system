package com.iodev.practicum.repository;

import com.iodev.practicum.model.StudentRegistration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

/**
 * Batch 16: wala nang sariling pagpaparehistro. Ang table ay kasaysayan na lang; ang RegistrationRetirement lang ang
 * bumabasa rito (ang mga naghihintay pa sa araw ng deploy).
 */
public interface StudentRegistrationRepository extends JpaRepository<StudentRegistration, Long> {

    /** Naghihintay pa (EMAIL_PENDING o PENDING), pinakaluma muna */
    @Query("select r from StudentRegistration r where r.status in ('EMAIL_PENDING', 'PENDING') order by r.id")
    List<StudentRegistration> findWaiting();
}
