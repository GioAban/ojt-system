package com.iodev.practicum.service;

import com.iodev.practicum.model.StaffAccountEvent;
import com.iodev.practicum.repository.StaffAccountEventRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/** Batch 27: nagtatala sa staff_account_events. Hindi kailanman tumatanggap ng password o token. */
@Service
public class StaffAccountEvents {

    private final StaffAccountEventRepository repo;

    public StaffAccountEvents(StaffAccountEventRepository repo) {
        this.repo = repo;
    }

    public void record(String accountType, Long accountId, String actorType, Long actorId, String type, String detail) {
        StaffAccountEvent e = new StaffAccountEvent();
        e.setAccountType(accountType);
        e.setAccountId(accountId);
        e.setActorType(actorType);
        e.setActorId(actorId);
        e.setType(type);
        e.setDetail(detail == null ? null : detail.length() > 600 ? detail.substring(0, 600) : detail);
        e.setCreatedAt(LocalDateTime.now());
        repo.save(e);
    }

    /** "luma → bago" ("—" kapag walang laman) */
    public static String change(String before, String after) {
        return (before == null || before.isBlank() ? "—" : before) + " → " + (after == null || after.isBlank() ? "—" : after);
    }
}
