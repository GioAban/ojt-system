package com.iodev.practicum.service;

import com.iodev.practicum.model.CoordinatorNotification;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.DocumentRequirementAttachment;
import com.iodev.practicum.model.SignedDtr;
import com.iodev.practicum.model.SignedWeeklyReport;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentNotification;
import com.iodev.practicum.service.StatusNotifier.PlacementChange;
import com.iodev.practicum.service.StatusNotifier.WorkChange;
import com.iodev.practicum.util.SubmissionStatus;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PostUpdate;

/**
 * Nakikita ang bawat pagbabago ng status (requirement, weekly report, DTR) at ng placement ng student,
 * saanmang screen ito ginawa (review, tracking, bulk, report). Ang ginawa ng coordinator lang ang
 * nagiging abiso; ang ginawa ng student mismo (hal. turn in) ay hindi.
 *
 * Mga ID lang ang kinukuha rito (walang query habang nagfa-flush); ang pangalan ay hinahanap pagkatapos ng commit.
 */
public class StatusChangeListener {

    @PostLoad
    public void loaded(Object entity) {
        remember(entity);
    }

    @PostPersist
    public void created(Object entity) {
        StatusEvents events = StatusEvents.get();
        if (events != null) {
            if (entity instanceof StudentNotification n && n.getStudentId() != null) {
                events.studentHint(n.getStudentId());
            } else if (entity instanceof CoordinatorNotification n && n.getCoordinatorId() != null) {
                events.coordinatorHint(n.getCoordinatorId());
            } else if (!(entity instanceof Student)) {
                // Bagong talaan ng status (wala pang record dati = Assigned)
                track(events, entity, null);
            }
        }
        remember(entity);
    }

    @PostUpdate
    public void updated(Object entity) {
        StatusEvents events = StatusEvents.get();
        if (events != null) {
            if (entity instanceof Student s) {
                trackStudent(events, s);
            } else {
                track(events, entity, loadedOf(entity));
            }
        }
        remember(entity);
    }

    // ---------------------------------------------------------------------

    private static void track(StatusEvents events, Object entity, String oldRaw) {
        if (!StatusEvents.staffActing()) return;
        String scope;
        Long refId;
        Long studentId;
        String newRaw;
        if (entity instanceof DocumentRequirementAttachment a) {
            scope = StudentWorkService.REQUIREMENT;
            refId = a.getDocumentRequirement() == null ? null : a.getDocumentRequirement().getId();
            studentId = a.getStudent() == null ? null : a.getStudent().getId();
            newRaw = a.getStatus();
        } else if (entity instanceof SignedWeeklyReport w) {
            scope = StudentWorkService.WEEKLY;
            refId = w.getMonthlyWeeklyReport() == null ? null : w.getMonthlyWeeklyReport().getId();
            studentId = w.getStudent() == null ? null : w.getStudent().getId();
            newRaw = w.getStatus();
        } else if (entity instanceof SignedDtr d) {
            scope = StudentWorkService.DTR;
            refId = d.getMonthlyDtr() == null ? null : d.getMonthlyDtr().getId();
            studentId = d.getStudent() == null ? null : d.getStudent().getId();
            newRaw = d.getStatus();
        } else {
            return;
        }
        if (refId == null || studentId == null) return;
        String oldKey = SubmissionStatus.key(oldRaw);
        String newKey = SubmissionStatus.key(newRaw);
        if (oldKey.equals(newKey)) return;
        events.work(new WorkChange(studentId, scope, refId, oldKey, newKey));
    }

    private static void trackStudent(StatusEvents events, Student s) {
        if (!StatusEvents.staffActing() || s.getId() == null) return;
        Long newDept = departmentId(s.getDepartment());
        String oldStatus = s.loadedStatus();
        Long oldDept = s.loadedDepartmentId();
        boolean statusChanged = !same(oldStatus, s.getStatus());
        boolean deptChanged = newDept != null && !newDept.equals(oldDept);
        if (!statusChanged && !deptChanged) return;
        events.placement(new PlacementChange(s.getId(), oldStatus, s.getStatus(), oldDept, newDept, false));
    }

    private static String loadedOf(Object entity) {
        if (entity instanceof DocumentRequirementAttachment a) return a.loadedStatus();
        if (entity instanceof SignedWeeklyReport w) return w.loadedStatus();
        if (entity instanceof SignedDtr d) return d.loadedStatus();
        return null;
    }

    private static void remember(Object entity) {
        if (entity instanceof DocumentRequirementAttachment a) a.rememberLoadedStatus(a.getStatus());
        else if (entity instanceof SignedWeeklyReport w) w.rememberLoadedStatus(w.getStatus());
        else if (entity instanceof SignedDtr d) d.rememberLoadedStatus(d.getStatus());
        else if (entity instanceof Student s) {
            s.rememberLoadedStatus(s.getStatus());
            s.rememberLoadedDepartmentId(departmentId(s.getDepartment()));
        }
    }

    private static Long departmentId(Department d) {
        return d == null ? null : d.getId();
    }

    private static boolean same(String a, String b) {
        return (a == null ? "" : a.trim()).equalsIgnoreCase(b == null ? "" : b.trim());
    }
}
