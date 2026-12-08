package com.iodev.practicum.repository;

import com.iodev.practicum.model.StaffAccountEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StaffAccountEventRepository extends JpaRepository<StaffAccountEvent, Long> {
    List<StaffAccountEvent> findByAccountTypeAndAccountIdOrderByIdAsc(String accountType, Long accountId);
}
