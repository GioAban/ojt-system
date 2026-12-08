package com.iodev.practicum.repository;

import com.iodev.practicum.model.SemesterReset;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SemesterResetRepository extends JpaRepository<SemesterReset, Long> {

    List<SemesterReset> findBySemesterIdAndStatusOrderByIdDesc(Long semesterId, String status);

    List<SemesterReset> findByStatusOrderByIdDesc(String status);

    List<SemesterReset> findTop50ByOrderByIdDesc();

    Optional<SemesterReset> findFirstBySemesterIdAndStatusNotOrderByIdDesc(Long semesterId, String status);
}
