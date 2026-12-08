package com.iodev.practicum.service;

import com.iodev.practicum.model.CoordinatorNotification;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.SubmissionEvent;
import com.iodev.practicum.repository.CoordinatorNotificationRepository;
import com.iodev.practicum.repository.SubmissionEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Batch 30: ang kasaysayan ng turn in / unsubmit / resubmit ng student (submission_events) at ang abiso sa coordinator
 * kapag may binawi. Pinagsasama ang mga unsubmit ng iisang student at uri sa loob ng 10 minuto sa iisang abiso.
 */
@Service
public class SubmissionHistory {

    private static final Logger log = LoggerFactory.getLogger(SubmissionHistory.class);

    /** Gaano katagal pinagsasama ang mga unsubmit sa iisang abiso */
    public static final long MERGE_MINUTES = 10;
    public static final String TYPE = "unsubmitted";
    /** May Checked na sa mga binawi: naka-highlight sa bell */
    public static final String TYPE_CHECKED = "unsubmitted_checked";

    /** Isang linya ng kasaysayan para sa student at coordinator */
    public record Line(String action, String label, String at, boolean wasChecked) {}

    private final SubmissionEventRepository events;
    private final CoordinatorNotificationRepository notifications;

    public SubmissionHistory(SubmissionEventRepository events, CoordinatorNotificationRepository notifications) {
        this.events = events;
        this.notifications = notifications;
    }

    /** Itinatala ang pagpasa: RESUBMITTED kung may naunang unsubmit, kung hindi TURNED_IN */
    public SubmissionEvent turnedIn(Student s, String scope, Long refId, String previousStatus) {
        boolean again = events.existsByStudentIdAndScopeAndRefIdAndAction(s.getId(), scope, refId,
                SubmissionEvent.UNSUBMITTED);
        return events.save(new SubmissionEvent(s, scope, refId,
                again ? SubmissionEvent.RESUBMITTED : SubmissionEvent.TURNED_IN, previousStatus));
    }

    /**
     * Itinatala ang pagbawi. Kapag naipasa ito bago ang Batch 30 (walang TURNED_IN), itinatala muna ang unang
     * pagpasa gamit ang dating batayan ng late (huling upload o huling pagbabago), para manatili ang "on time / late".
     */
    public SubmissionEvent unsubmitted(Student s, String scope, Long refId, String previousStatus,
                                       BigDecimal previousHours, Integer previousRating, Timestamp legacyTurnIn) {
        if (!events.existsByStudentIdAndScopeAndRefIdAndAction(s.getId(), scope, refId, SubmissionEvent.TURNED_IN)) {
            SubmissionEvent first = new SubmissionEvent(s, scope, refId, SubmissionEvent.TURNED_IN, null);
            if (legacyTurnIn != null) first.setCreatedAt(legacyTurnIn);
            events.save(first);
        }
        SubmissionEvent e = new SubmissionEvent(s, scope, refId, SubmissionEvent.UNSUBMITTED, previousStatus);
        if (e.isWasChecked()) {
            e.setPreviousHours(previousHours);
            e.setPreviousRating(previousRating);
        }
        return events.save(e);
    }

    public List<Line> lines(Long studentId, String scope, Long refId) {
        return events.findByStudentIdAndScopeAndRefIdOrderByIdAsc(studentId, scope, refId).stream()
                .map(SubmissionHistory::line).toList();
    }

    static Line line(SubmissionEvent e) {
        String label = switch (e.getAction()) {
            case SubmissionEvent.UNSUBMITTED -> e.isWasChecked() ? "Unsubmitted (was Checked)" : "Unsubmitted";
            case SubmissionEvent.RESUBMITTED -> "Resubmitted";
            default -> "Turned in";
        };
        return new Line(e.getAction(), label, e.getCreatedAt() == null ? null : e.getCreatedAt().toInstant().toString(),
                e.isWasChecked());
    }

    // ---- abiso sa coordinator ----

    /**
     * Isang abiso bawat binawi, pinagsasama bawat student at uri sa loob ng 10 minuto. Minamarkahang nabasa ang
     * lumang "turned in" ng parehong gawain (Q7). Hindi nito sinisira ang pag-unsubmit kapag pumalya.
     */
    public void notifyUnsubmit(Student s, String scope, Long refId, String title, boolean wasChecked) {
        try {
            if (s.getCoordinator() == null) return;
            Long coordinatorId = s.getCoordinator().getId();
            String link = CoordinatorNotifier.workLink(scope, refId, s.getId());
            LocalDateTime now = LocalDateTime.now();
            Timestamp since = Timestamp.valueOf(now.minusMinutes(MERGE_MINUTES));

            CoordinatorNotification group = null;
            for (CoordinatorNotification n : notifications.findByCoordinatorIdAndStudentIdAndReadAtIsNullOrderByIdDesc(
                    coordinatorId, s.getId())) {
                if ("turned_in".equals(n.getType()) && link.equals(n.getLink())) {
                    n.setReadAt(now); // luma na: binawi na ng student
                    notifications.save(n);
                    continue;
                }
                if (group == null && n.getType() != null && n.getType().startsWith(TYPE) && n.getCreatedAt() != null
                        && !n.getCreatedAt().before(since) && scope.equals(scopeOf(n.getLink()))) {
                    group = n;
                }
            }

            String name = fullName(s);
            if (group == null) {
                String text = wasChecked
                        ? "It was already Checked. It needs to be checked again after the student turns it in."
                        : "It was waiting to be checked.";
                notifications.save(new CoordinatorNotification(coordinatorId, s.getId(),
                        wasChecked ? TYPE_CHECKED : TYPE,
                        wasChecked ? name + " took back " + title + " (it was Checked)" : name + " unsubmitted " + title,
                        text, link));
                return;
            }

            // Pinagsasama: binibilang ang mga binawi sa uring ito mula nang magawa ang abiso (ang unang pagbawi ay
            // naitala ilang millisecond bago ang abiso, kaya may 2 segundong palugit)
            Set<Long> items = new LinkedHashSet<>();
            Set<Long> checked = new LinkedHashSet<>();
            Timestamp from = Timestamp.from(group.getCreatedAt().toInstant().minusSeconds(2));
            for (SubmissionEvent e : events.findByStudentIdAndScopeAndActionAndCreatedAtGreaterThanEqualOrderByIdAsc(
                    s.getId(), scope, SubmissionEvent.UNSUBMITTED, from)) {
                items.add(e.getRefId());
                if (e.isWasChecked()) checked.add(e.getRefId());
            }
            items.add(refId);
            if (wasChecked) checked.add(refId);
            int count = items.size();
            group.setType(checked.isEmpty() ? TYPE : TYPE_CHECKED);
            group.setTitle(count == 1
                    ? (checked.isEmpty() ? name + " unsubmitted " + title : name + " took back " + title + " (it was Checked)")
                    : name + " unsubmitted " + count + " " + plural(scope));
            group.setMessage(checked.isEmpty() ? "They were waiting to be checked."
                    : checked.size() + " of them " + (checked.size() == 1 ? "was" : "were")
                    + " already Checked and need" + (checked.size() == 1 ? "s" : "") + " to be checked again. Latest: "
                    + title);
            group.setLink(link);
            notifications.save(group);
        } catch (RuntimeException e) {
            log.warn("Couldn't save the unsubmit notification", e);
        }
    }

    static String plural(String scope) {
        return switch (scope) {
            case StudentWorkService.WEEKLY -> "weekly reports";
            case StudentWorkService.DTR -> "DTRs";
            default -> "requirements";
        };
    }

    /** Ang uri ng gawain mula sa link ng abiso (workLink) */
    static String scopeOf(String link) {
        if (link == null) return null;
        if (link.startsWith("/coordinator/document-requirements/dtr/")) return StudentWorkService.DTR;
        if (link.startsWith("/coordinator/document-requirements/weekly/")) return StudentWorkService.WEEKLY;
        if (link.startsWith("/coordinator/document-requirements/")) return StudentWorkService.REQUIREMENT;
        return null;
    }

    private static String fullName(Student s) {
        String first = s.getFirstname() == null ? "" : s.getFirstname().trim();
        String last = s.getLastname() == null ? "" : s.getLastname().trim();
        String name = (first + " " + last).trim();
        return name.isEmpty() ? "A student" : name;
    }
}
