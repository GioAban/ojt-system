package com.iodev.practicum.repository;

import com.iodev.practicum.model.PendingFileDeletion;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** Batch 31: mga file na hindi pa nabubura (tingnan ang PendingFileCleanup) */
public interface PendingFileDeletionRepository extends JpaRepository<PendingFileDeletion, Long> {

    List<PendingFileDeletion> findAllByOrderByIdAsc(Pageable page);
}
