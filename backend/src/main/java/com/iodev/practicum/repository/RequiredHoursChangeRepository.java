package com.iodev.practicum.repository;

import com.iodev.practicum.model.RequiredHoursChange;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RequiredHoursChangeRepository extends JpaRepository<RequiredHoursChange, Long> {

    /** Pinakabago ang una */
    List<RequiredHoursChange> findByStudentIdOrderByIdDesc(Long studentId);

    Optional<RequiredHoursChange> findFirstByProgramIdAndKindOrderByIdDesc(Long programId, String kind);
}
