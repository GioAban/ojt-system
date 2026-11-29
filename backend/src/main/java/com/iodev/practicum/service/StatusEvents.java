package com.iodev.practicum.service;

import com.iodev.practicum.service.StatusNotifier.PlacementChange;
import com.iodev.practicum.service.StatusNotifier.WorkChange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tinitipon ang mga pagbabagong ginawa ng coordinator sa loob ng isang transaction (galing sa
 * {@link StatusChangeListener}), at pagkatapos ma-commit: nagpapadala ng abiso at ng real-time na pahiwatig.
 * Kapag na-rollback, walang naipapadala.
 *
 * Isang beses lang bawat gawain sa isang transaction: ang unang lumang status at ang huling bago
 * (hal. maraming file ng iisang requirement = isang abiso).
 */
@Component
public class StatusEvents {

    private static final Logger log = LoggerFactory.getLogger(StatusEvents.class);

    /** Para sa JPA listener, na hindi Spring bean */
    private static volatile StatusEvents instance;

    @Autowired private StatusNotifier notifier;
    @Autowired private EventHub hub;
    @Autowired private JdbcTemplate jdbc;

    @jakarta.annotation.PostConstruct
    void register() {
        instance = this;
    }

    static StatusEvents get() {
        return instance;
    }

    /** Ang tinipon sa kasalukuyang transaction */
    static final class Batch {
        final Map<String, WorkChange> work = new LinkedHashMap<>();
        final Map<Long, PlacementChange> placement = new LinkedHashMap<>();
        final Set<Long> skipAssignment = new HashSet<>();
        final Set<Long> studentHints = new LinkedHashSet<>();
        final Set<Long> coordinatorHints = new LinkedHashSet<>();
        /** Naipadala na: ang mga susunod na pagbabago (hal. sa bagong transaction sa afterCommit) ay sa bagong batch */
        boolean done;
    }

    // ---------------------------------------------------------------------
    // Pagtitipon
    // ---------------------------------------------------------------------

    /** Coordinator (o director) ang gumagawa, hindi ang student at hindi ang scheduled job */
    public static boolean staffActing() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return false;
        boolean any = false;
        for (GrantedAuthority a : auth.getAuthorities()) {
            String name = a.getAuthority();
            if ("ROLE_STUDENT".equals(name)) return false;
            if (name != null && name.startsWith("ROLE_")) any = true;
        }
        return any;
    }

    void work(WorkChange c) {
        Batch b = batch();
        String key = c.scope() + ":" + c.studentId() + ":" + c.refId();
        WorkChange prev = b.work.get(key);
        b.work.put(key, prev == null ? c
                : new WorkChange(c.studentId(), c.scope(), c.refId(), prev.oldKey(), c.newKey()));
        flushIfNoTransaction(b);
    }

    void placement(PlacementChange c) {
        Batch b = batch();
        PlacementChange prev = b.placement.get(c.studentId());
        b.placement.put(c.studentId(), prev == null ? c
                : new PlacementChange(c.studentId(), prev.oldStatus(), c.newStatus(), prev.oldDepartmentId(),
                        c.newDepartmentId(), false));
        flushIfNoTransaction(b);
    }

    /** May bagong abiso para sa student (anumang pinagmulan): sabihan ang bukas na app */
    void studentHint(long studentId) {
        Batch b = batch();
        b.studentHints.add(studentId);
        flushIfNoTransaction(b);
    }

    void coordinatorHint(long coordinatorId) {
        Batch b = batch();
        b.coordinatorHints.add(coordinatorId);
        flushIfNoTransaction(b);
    }

    /**
     * Huwag magpadala ng "You were assigned" sa transaction na ito (hal. Accept &amp; deploy, na may
     * sariling abiso na kasama na ang department).
     */
    public static void skipAssignmentNotice(long studentId) {
        StatusEvents e = instance;
        if (e != null) e.batch().skipAssignment.add(studentId);
    }

    /**
     * Pahiwatig agad sa bukas na app ng mga student. Tawagin lang kapag naka-commit na ang abiso
     * (hal. sa afterCommit, pagkatapos ng abisong isinulat sa JDBC).
     */
    public static void hintStudentsNow(Collection<Long> studentIds) {
        StatusEvents e = instance;
        if (e == null || studentIds.isEmpty() || e.hub.openCount() == 0) return;
        try {
            e.hub.publish(e.emails("select email from students where id in (%s)", studentIds),
                    "{\"type\":\"notifications\"}");
        } catch (RuntimeException ex) {
            log.warn("Couldn't send the real-time hint", ex);
        }
    }

    private static final Object KEY = new Object();

    private Batch batch() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return new Batch();
        Batch b = (Batch) TransactionSynchronizationManager.getResource(KEY);
        if (b != null && b.done) {
            TransactionSynchronizationManager.unbindResource(KEY);
            b = null;
        }
        if (b == null) {
            Batch created = new Batch();
            TransactionSynchronizationManager.bindResource(KEY, created);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatch(created);
                }

                @Override
                public void afterCompletion(int status) {
                    TransactionSynchronizationManager.unbindResourceIfPossible(KEY);
                }
            });
            b = created;
        }
        return b;
    }

    private void flushIfNoTransaction(Batch b) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) dispatch(b);
    }

    // ---------------------------------------------------------------------
    // Pagpapadala (pagkatapos ng commit)
    // ---------------------------------------------------------------------

    void dispatch(Batch b) {
        b.done = true;
        Set<Long> students = new LinkedHashSet<>(b.studentHints);
        try {
            students.addAll(notifier.notifyWork(b.work.values()));
        } catch (RuntimeException e) {
            log.warn("Couldn't save the status notifications", e);
        }
        try {
            List<PlacementChange> placement = new ArrayList<>();
            for (PlacementChange c : b.placement.values()) {
                placement.add(b.skipAssignment.contains(c.studentId())
                        ? new PlacementChange(c.studentId(), c.oldStatus(), c.newStatus(), c.oldDepartmentId(),
                                c.newDepartmentId(), true)
                        : c);
            }
            students.addAll(notifier.notifyPlacement(placement));
        } catch (RuntimeException e) {
            log.warn("Couldn't save the placement notifications", e);
        }
        // Kahit walang abiso (hal. Assigned -> Assigned), sabihan ang bukas na app na may nagbago
        for (WorkChange c : b.work.values()) students.add(c.studentId());
        for (PlacementChange c : b.placement.values()) students.add(c.studentId());

        // Walang bukas na stream: walang kailangang hanapin
        if (hub.openCount() == 0) return;
        try {
            if (!students.isEmpty()) hub.publish(emails("select email from students where id in (%s)", students),
                    "{\"type\":\"notifications\"}");
            if (!b.coordinatorHints.isEmpty()) hub.publish(
                    emails("select u.email from coordinators c join users u on u.id = c.user_id where c.id in (%s)",
                            b.coordinatorHints),
                    "{\"type\":\"notifications\"}");
        } catch (RuntimeException e) {
            log.warn("Couldn't send the real-time hint", e);
        }
    }

    private List<String> emails(String sql, Collection<Long> ids) {
        if (ids.isEmpty()) return List.of();
        String marks = String.join(",", Collections.nCopies(ids.size(), "?"));
        return jdbc.queryForList(String.format(sql, marks), String.class, ids.toArray());
    }
}
