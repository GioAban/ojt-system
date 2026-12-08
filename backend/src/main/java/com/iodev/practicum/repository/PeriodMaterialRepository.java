package com.iodev.practicum.repository;

import com.iodev.practicum.model.PeriodMaterial;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Batch 31: mga file ng coordinator sa isang weekly report period o DTR month */
public interface PeriodMaterialRepository extends JpaRepository<PeriodMaterial, Long> {

    List<PeriodMaterial> findByMonthlyWeeklyReportIdOrderByIdAsc(Long weeklyId);

    List<PeriodMaterial> findByMonthlyDtrIdOrderByIdAsc(Long dtrId);

    Optional<PeriodMaterial> findByIdAndMonthlyWeeklyReportId(Long id, Long weeklyId);

    Optional<PeriodMaterial> findByIdAndMonthlyDtrId(Long id, Long dtrId);

    long countByMonthlyWeeklyReportId(Long weeklyId);

    long countByMonthlyDtrId(Long dtrId);
}
