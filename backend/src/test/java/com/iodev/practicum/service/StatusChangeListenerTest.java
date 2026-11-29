package com.iodev.practicum.service;

import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.DocumentRequirement;
import com.iodev.practicum.model.DocumentRequirementAttachment;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.service.StatusNotifier.PlacementChange;
import com.iodev.practicum.service.StatusNotifier.WorkChange;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Ang daan mula sa pagbabago ng entity hanggang sa abiso: coordinator lang, pagkatapos ng commit lang,
 * isang abiso bawat gawain kahit maraming file, at wala kapag na-rollback.
 */
class StatusChangeListenerTest {

    private final StatusChangeListener listener = new StatusChangeListener();
    private StatusNotifier notifier;

    @BeforeEach
    void setUp() {
        notifier = mock(StatusNotifier.class);
        when(notifier.notifyWork(anyCollection())).thenReturn(Set.of());
        when(notifier.notifyPlacement(anyCollection())).thenReturn(Set.of());
        EventHub hub = mock(EventHub.class);
        StatusEvents events = new StatusEvents();
        ReflectionTestUtils.setField(events, "notifier", notifier);
        ReflectionTestUtils.setField(events, "hub", hub);
        ReflectionTestUtils.setField(events, "jdbc", mock(JdbcTemplate.class));
        events.register();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        for (Object key : new ArrayList<>(TransactionSynchronizationManager.getResourceMap().keySet())) {
            TransactionSynchronizationManager.unbindResource(key);
        }
    }

    private static void actAs(String role) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "someone@ucu.edu.ph", null, List.of(new SimpleGrantedAuthority(role))));
    }

    private static Student student(long id) {
        Student s = new Student();
        s.setId(id);
        return s;
    }

    private DocumentRequirementAttachment loadedAttachment(long studentId, long requirementId, String status) {
        DocumentRequirement r = new DocumentRequirement();
        r.setId(requirementId);
        DocumentRequirementAttachment a = new DocumentRequirementAttachment();
        a.setStudent(student(studentId));
        a.setDocumentRequirement(r);
        a.setStatus(status);
        listener.loaded(a);
        return a;
    }

    @SuppressWarnings("unchecked")
    private List<WorkChange> capturedWork() {
        ArgumentCaptor<Collection<WorkChange>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(notifier).notifyWork(captor.capture());
        return new ArrayList<>(captor.getValue());
    }

    private static void commit() {
        for (TransactionSynchronization s : TransactionSynchronizationManager.getSynchronizations()) s.afterCommit();
        for (TransactionSynchronization s : TransactionSynchronizationManager.getSynchronizations()) {
            s.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        }
    }

    @Test
    void coordinatorCheckNotifiesWithOldAndNewStatus() {
        actAs("ROLE_COORDINATOR");
        DocumentRequirementAttachment a = loadedAttachment(7, 3, "For Checking");
        a.setStatus("Checked");
        listener.updated(a);

        List<WorkChange> changes = capturedWork();
        assertEquals(List.of(new WorkChange(7, "requirement", 3, "FOR_CHECKING", "CHECKED")), changes);
    }

    @Test
    void studentTurningInDoesNotNotify() {
        actAs("ROLE_STUDENT");
        DocumentRequirementAttachment a = loadedAttachment(7, 3, "Assigned");
        a.setStatus("For Checking");
        listener.updated(a);

        verify(notifier, never()).notifyWork(any());
    }

    @Test
    void scheduledJobWithoutUserDoesNotNotify() {
        DocumentRequirementAttachment a = loadedAttachment(7, 3, "For Checking");
        a.setStatus("Checked");
        listener.updated(a);

        verify(notifier, never()).notifyWork(any());
    }

    @Test
    void sameStatusDoesNotNotify() {
        actAs("ROLE_COORDINATOR");
        DocumentRequirementAttachment a = loadedAttachment(7, 3, "checked");
        a.setStatus("Checked");
        listener.updated(a);

        verify(notifier, never()).notifyWork(any());
    }

    @Test
    void newRecordIsChangeFromAssigned() {
        actAs("ROLE_COORDINATOR");
        DocumentRequirement r = new DocumentRequirement();
        r.setId(3L);
        DocumentRequirementAttachment a = new DocumentRequirementAttachment();
        a.setStudent(student(7));
        a.setDocumentRequirement(r);
        a.setStatus("Invalid");
        listener.created(a);

        assertEquals(List.of(new WorkChange(7, "requirement", 3, "ASSIGNED", "INVALID")), capturedWork());
    }

    @Test
    void waitsForCommitAndSendsOneNoticePerItem() {
        actAs("ROLE_COORDINATOR");
        TransactionSynchronizationManager.initSynchronization();

        // Dalawang file ng iisang requirement: iisang abiso
        DocumentRequirementAttachment first = loadedAttachment(7, 3, "For Checking");
        DocumentRequirementAttachment second = loadedAttachment(7, 3, "For Checking");
        first.setStatus("Checked");
        second.setStatus("Checked");
        listener.updated(first);
        listener.updated(second);

        verify(notifier, never()).notifyWork(any());
        commit();

        assertEquals(List.of(new WorkChange(7, "requirement", 3, "FOR_CHECKING", "CHECKED")), capturedWork());
    }

    @Test
    void rollbackSendsNothing() {
        actAs("ROLE_COORDINATOR");
        TransactionSynchronizationManager.initSynchronization();

        DocumentRequirementAttachment a = loadedAttachment(7, 3, "For Checking");
        a.setStatus("Checked");
        listener.updated(a);

        for (TransactionSynchronization s : TransactionSynchronizationManager.getSynchronizations()) {
            s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        }
        verify(notifier, never()).notifyWork(any());
    }

    @Test
    void changedBackAndForthKeepsFirstOldAndLastNew() {
        actAs("ROLE_COORDINATOR");
        TransactionSynchronizationManager.initSynchronization();

        DocumentRequirementAttachment a = loadedAttachment(7, 3, "For Checking");
        a.setStatus("Invalid");
        listener.updated(a);
        a.setStatus("Checked");
        listener.updated(a);
        commit();

        assertEquals(List.of(new WorkChange(7, "requirement", 3, "FOR_CHECKING", "CHECKED")), capturedWork());
    }

    @Test
    @SuppressWarnings("unchecked")
    void approvalAndAssignmentAreTracked() {
        actAs("ROLE_COORDINATOR");
        Student s = student(9);
        s.setStatus("For Approval");
        listener.loaded(s);

        s.setStatus("Approved");
        listener.updated(s);

        ArgumentCaptor<Collection<PlacementChange>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(notifier).notifyPlacement(captor.capture());
        PlacementChange c = captor.getValue().iterator().next();
        assertEquals("For Approval", c.oldStatus());
        assertEquals("Approved", c.newStatus());
    }

    @Test
    @SuppressWarnings("unchecked")
    void acceptAndDeploySkipsTheAssignmentNotice() {
        actAs("ROLE_COORDINATOR");
        TransactionSynchronizationManager.initSynchronization();
        Student s = student(9);
        s.setStatus("Approved");
        listener.loaded(s);

        StatusEvents.skipAssignmentNotice(9);
        Department d = new Department();
        d.setId(4L);
        s.setDepartment(d);
        s.setStatus("Deployed");
        listener.updated(s);
        commit();

        ArgumentCaptor<Collection<PlacementChange>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(notifier, times(1)).notifyPlacement(captor.capture());
        PlacementChange c = captor.getValue().iterator().next();
        assertEquals(4L, c.newDepartmentId());
        assertTrue(c.skipAssignment());
    }
}
