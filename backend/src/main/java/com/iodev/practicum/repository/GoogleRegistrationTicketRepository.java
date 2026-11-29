package com.iodev.practicum.repository;

import com.iodev.practicum.model.GoogleRegistrationTicket;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface GoogleRegistrationTicketRepository extends JpaRepository<GoogleRegistrationTicket, Long> {

    Optional<GoogleRegistrationTicket> findByTokenHash(String tokenHash);

    /** Isang beses lang: 1 = nagamit ngayon; 0 = nagamit na o expired (sabay na pagpasa ay isa lang ang mananalo) */
    // Walang clearAutomatically: hindi dapat matanggal sa session ang link at coordinator na kasalukuyang gamit
    @Modifying
    @Query("update GoogleRegistrationTicket t set t.usedAt = :now "
            + "where t.id = :id and t.usedAt is null and t.expiresAt > :now")
    int consume(@Param("id") Long id, @Param("now") LocalDateTime now);

    @Modifying
    @Query("delete from GoogleRegistrationTicket t where t.expiresAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") LocalDateTime cutoff);
}
