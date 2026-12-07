package com.iodev.practicum.repository;

import com.iodev.practicum.model.PrivacyNoticeSetting;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PrivacyNoticeSettingRepository extends JpaRepository<PrivacyNoticeSetting, Long> {

    /** Ang kasalukuyang halaga (pinakabagong row) */
    Optional<PrivacyNoticeSetting> findTopByOrderByIdDesc();

    /** Ang huling 10 pagbabago, para sa "Change history" */
    List<PrivacyNoticeSetting> findTop10ByOrderByIdDesc();
}
