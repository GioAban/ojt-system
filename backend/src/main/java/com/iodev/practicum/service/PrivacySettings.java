package com.iodev.practicum.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Bersyon ng Privacy Notice (RA 10173). Batch 23: ang contact at retention ay nasa PrivacyNoticeService (itinatakda
 * ng director sa Settings), hindi na sa env; ang lumang PRIVACY_DPO_* sa .env ay hindi na binabasa.
 * Palitan ang notice-version kapag binago ang teksto ng notice; tatanungin ulit ang mga student.
 */
@Component
public class PrivacySettings {

    @Value("${app.privacy.notice-version}")
    private String noticeVersion;

    public String getNoticeVersion() { return noticeVersion; }

    /** Kailangan bang ipakita ulit ang acknowledgement: wala pang bersyon o iba na sa kasalukuyan */
    public boolean needsAcknowledgement(String acknowledgedVersion) {
        return acknowledgedVersion == null || acknowledgedVersion.isBlank()
                || !acknowledgedVersion.trim().equals(noticeVersion);
    }
}
