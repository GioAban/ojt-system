package com.iodev.practicum.repository;

import com.iodev.practicum.model.SubmissionEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.sql.Timestamp;
import java.util.Collection;
import java.util.List;

/** Batch 30: kasaysayan ng turn in / unsubmit / resubmit */
public interface SubmissionEventRepository extends JpaRepository<SubmissionEvent, Long> {

    List<SubmissionEvent> findByStudentIdAndScopeAndRefIdOrderByIdAsc(Long studentId, String scope, Long refId);

    boolean existsByStudentIdAndScopeAndRefIdAndAction(Long studentId, String scope, Long refId, String action);

    /** Mga unsubmit ng student sa isang uri mula sa oras na ito (para sa pinagsamang abiso) */
    List<SubmissionEvent> findByStudentIdAndScopeAndActionAndCreatedAtGreaterThanEqualOrderByIdAsc(
            Long studentId, String scope, String action, Timestamp since);

    /** Ang unang pagpasa (TURNED_IN) ng bawat student sa mga gawaing ito: student id, ref id, oras */
    @Query("select e.student.id, e.refId, min(e.createdAt) from SubmissionEvent e where e.scope = :scope "
            + "and e.refId in :refIds and e.action = 'TURNED_IN' group by e.student.id, e.refId")
    List<Object[]> firstTurnIns(@Param("scope") String scope, @Param("refIds") Collection<Long> refIds);

    @Query("select min(e.createdAt) from SubmissionEvent e where e.student.id = :studentId and e.scope = :scope "
            + "and e.refId = :refId and e.action = 'TURNED_IN'")
    Timestamp firstTurnIn(@Param("studentId") Long studentId, @Param("scope") String scope, @Param("refId") Long refId);
}
