package com.iodev.practicum.service;

import com.iodev.practicum.model.Director;
import com.iodev.practicum.model.PrivacyNoticeSetting;
import com.iodev.practicum.repository.PrivacyNoticeSettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Batch 23: ang contact ("Questions or requests about your data") at ang retention ng Privacy Notice. Itinatakda ng
 * director sa Settings; wala na sa .env. Bawat save o clear ay bagong row (talaan ng sino at kailan).
 * Walang contact = "Please contact your coordinator." Hindi binabago ang notice version (walang bagong pagkilala).
 */
@Service
public class PrivacyNoticeService {

    /** Kinukumpleto ang "We keep your records for …" kapag walang itinakda ang director */
    public static final String DEFAULT_RETENTION = "as long as the university needs them for your OJT and its records rules";

    public static final int NAME_MAX = 120;
    public static final int POSITION_MAX = 120;
    public static final int EMAIL_MAX = 254;
    public static final int PHONE_MAX = 40;
    public static final int RETENTION_MAX = 300;

    private static final Pattern EMAIL = Pattern.compile("^[^\\s@<>]+@[^\\s@<>]+\\.[^\\s@<>]+$");
    private static final Pattern PHONE = Pattern.compile("^[0-9 +\\-()/]+$");
    /** Plain text lang ang notice: walang control character at walang < o > */
    private static final Pattern UNSAFE = Pattern.compile("[\\p{Cntrl}<>]");

    /** Ang nakikita ng publiko: ito lang, walang anumang tungkol sa account ng director */
    public record Contact(String name, String position, String email, String phone) {}

    public record PublicInfo(Contact contact, String retention, String version) {}

    public record HistoryItem(String action, String changedBy, String changedAt) {}

    public record AdminView(Contact contact, String retention, String defaultRetention, boolean retentionIsDefault,
                            String changedBy, String changedAt, List<HistoryItem> history, Limits limits) {}

    public record Limits(int name, int position, int email, int phone, int retention) {}

    public record Input(String name, String position, String email, String phone, String retention) {}

    private final PrivacyNoticeSettingRepository repo;
    private final PrivacySettings settings;

    public PrivacyNoticeService(PrivacyNoticeSettingRepository repo, PrivacySettings settings) {
        this.repo = repo;
        this.settings = settings;
    }

    @Transactional(readOnly = true)
    public PublicInfo publicInfo() {
        PrivacyNoticeSetting cur = repo.findTopByOrderByIdDesc().orElse(null);
        return new PublicInfo(contactOf(cur), retentionOf(cur), settings.getNoticeVersion());
    }

    @Transactional(readOnly = true)
    public AdminView adminView() {
        PrivacyNoticeSetting cur = repo.findTopByOrderByIdDesc().orElse(null);
        List<HistoryItem> history = repo.findTop10ByOrderByIdDesc().stream()
                .map(r -> new HistoryItem(r.getAction(), r.getChangedByName(), r.getChangedAt().toString()))
                .toList();
        return new AdminView(contactOf(cur), retentionOf(cur), DEFAULT_RETENTION, cur == null || cur.getRetention() == null,
                cur == null ? null : cur.getChangedByName(), cur == null ? null : cur.getChangedAt().toString(),
                history, new Limits(NAME_MAX, POSITION_MAX, EMAIL_MAX, PHONE_MAX, RETENTION_MAX));
    }

    /** Sine-save ang buong form (bagong row). FieldErrorsException (400) kapag may mali. */
    @Transactional
    public AdminView save(Director by, Input in) {
        String name = clean(in == null ? null : in.name());
        String position = clean(in == null ? null : in.position());
        String email = clean(in == null ? null : in.email());
        String phone = clean(in == null ? null : in.phone());
        String retention = clean(in == null ? null : in.retention());

        FieldErrors e = new FieldErrors();
        check(e, "name", name, NAME_MAX, "Contact name");
        check(e, "position", position, POSITION_MAX, "Position / office");
        check(e, "email", email, EMAIL_MAX, "Email");
        check(e, "phone", phone, PHONE_MAX, "Phone");
        check(e, "retention", retention, RETENTION_MAX, "This text");
        if (email == null && (name != null || position != null || phone != null)) {
            e.add("email", "Add an email so students can reach this contact.");
        }
        if (email != null && !EMAIL.matcher(email).matches()) {
            e.add("email", "Email doesn't look right (example: privacy@school.edu.ph).");
        }
        if (phone != null && !PHONE.matcher(phone).matches()) {
            e.add("phone", "Use numbers, spaces and + - ( ) / only.");
        }
        if (!e.isEmpty()) throw new StudentSetupService.FieldErrorsException(e);

        PrivacyNoticeSetting row = row(by, PrivacyNoticeSetting.SAVED);
        row.setContactName(name);
        row.setContactPosition(position);
        row.setContactEmail(email);
        row.setContactPhone(phone);
        row.setRetention(retention);
        repo.save(row);
        return adminView();
    }

    /** Inaalis ang contact (bagong row); nananatili ang retention */
    @Transactional
    public AdminView clearContact(Director by) {
        PrivacyNoticeSetting cur = repo.findTopByOrderByIdDesc().orElse(null);
        PrivacyNoticeSetting row = row(by, PrivacyNoticeSetting.CONTACT_CLEARED);
        row.setRetention(cur == null ? null : cur.getRetention());
        repo.save(row);
        return adminView();
    }

    private static PrivacyNoticeSetting row(Director by, String action) {
        PrivacyNoticeSetting row = new PrivacyNoticeSetting();
        row.setAction(action);
        row.setChangedByDirectorId(by.getId());
        String who = by.getFullname() == null || by.getFullname().isBlank() ? "Director" : by.getFullname().trim();
        row.setChangedByName(who.length() > 255 ? who.substring(0, 255) : who);
        row.setChangedAt(LocalDateTime.now().withNano(0));
        return row;
    }

    private static Contact contactOf(PrivacyNoticeSetting cur) {
        if (cur == null || cur.getContactEmail() == null || cur.getContactEmail().isBlank()) return null;
        return new Contact(cur.getContactName(), cur.getContactPosition(), cur.getContactEmail(), cur.getContactPhone());
    }

    private static String retentionOf(PrivacyNoticeSetting cur) {
        return cur == null || cur.getRetention() == null || cur.getRetention().isBlank() ? DEFAULT_RETENTION : cur.getRetention();
    }

    /** Trim; walang laman (o puro espasyo) = hindi itinakda */
    static String clean(String v) {
        if (v == null) return null;
        String t = v.trim();
        return t.isEmpty() ? null : t;
    }

    private static void check(FieldErrors e, String field, String value, int max, String label) {
        if (value == null) return;
        if (value.length() > max) e.add(field, label + " is too long (up to " + max + " characters).");
        if (UNSAFE.matcher(value).find()) e.add(field, "Remove the < > signs and line breaks.");
    }
}
