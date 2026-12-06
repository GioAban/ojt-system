package com.iodev.practicum.repository;

import com.iodev.practicum.model.StudentAccountEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface StudentAccountEventRepository extends JpaRepository<StudentAccountEvent, Long> {

    @Query("select e from StudentAccountEvent e where e.studentId = :studentId order by e.createdAt desc, e.id desc")
    List<StudentAccountEvent> latest(@Param("studentId") Long studentId, Pageable page);

    List<StudentAccountEvent> findByStudentIdAndType(Long studentId, String type);
}
