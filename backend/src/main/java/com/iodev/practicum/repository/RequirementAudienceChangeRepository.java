package com.iodev.practicum.repository;

import com.iodev.practicum.model.RequirementAudienceChange;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RequirementAudienceChangeRepository extends JpaRepository<RequirementAudienceChange, Long> {
    List<RequirementAudienceChange> findByRequirementIdOrderByIdAsc(Long requirementId);
}
