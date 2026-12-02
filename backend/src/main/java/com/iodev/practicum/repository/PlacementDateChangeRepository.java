package com.iodev.practicum.repository;

import com.iodev.practicum.model.PlacementDateChange;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PlacementDateChangeRepository extends JpaRepository<PlacementDateChange, Long> {

    /** Pinakabago ang una */
    List<PlacementDateChange> findByStudentIdOrderByIdDesc(Long studentId);
}
