package com.iodev.practicum.service;

import com.iodev.practicum.service.StatusNotifier.Note;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Mga tuntunin ng abiso sa status: kailan nagpapadala at ano ang sinasabi. */
class StatusNotifierTest {

    @Test
    void checkedSaysComplete() {
        Note n = StatusNotifier.workNote("requirement", 12, "Resume", "FOR_CHECKING", "CHECKED");
        assertEquals("Resume was checked", n.title());
        assertEquals("Your coordinator checked this. It's now complete.", n.message());
        assertEquals("status_checked:requirement:12", n.type());
    }

    @Test
    void invalidSaysReturned() {
        Note n = StatusNotifier.workNote("weekly", 3, "Week of Jan 6 - Jan 10", "FOR_CHECKING", "INVALID");
        assertEquals("Week of Jan 6 - Jan 10 was returned", n.title());
        assertTrue(n.message().contains("submit again"));
    }

    @Test
    void reopenedAndMarkedSubmitted() {
        assertEquals("DTR was reopened", StatusNotifier.workNote("dtr", 1, "DTR", "CHECKED", "ASSIGNED").title());
        assertEquals("DTR is marked as submitted",
                StatusNotifier.workNote("dtr", 1, "DTR", "CHECKED", "FOR_CHECKING").title());
    }

    @Test
    void noNoticeWhenStatusDidNotChange() {
        assertNull(StatusNotifier.workNote("requirement", 1, "Resume", "CHECKED", "CHECKED"));
        // Walang record dati = Assigned
        assertNull(StatusNotifier.workNote("requirement", 1, "Resume", null, "ASSIGNED"));
    }

    @Test
    void newRecordCountsAsChangeFromAssigned() {
        assertEquals("Resume was checked", StatusNotifier.workNote("requirement", 1, "Resume", null, "CHECKED").title());
    }

    @Test
    void typeNeverExceedsColumnLength() {
        Note n = StatusNotifier.workNote("requirement", Long.MAX_VALUE, "X", "ASSIGNED", "FOR_CHECKING");
        assertTrue(n.type().length() <= 50, n.type());
    }

    @Test
    void blankTitleFallsBack() {
        assertEquals("Your work was checked", StatusNotifier.workNote("requirement", 1, " ", "ASSIGNED", "CHECKED").title());
    }

    @Test
    void approvedOnlyOnRealChange() {
        assertTrue(StatusNotifier.becameApproved("For Approval", "Approved"));
        assertTrue(StatusNotifier.becameApproved(null, "approved"));
        assertFalse(StatusNotifier.becameApproved("Approved", "Approved"));
        // Inalis lang sa company: hindi bagong pag-apruba
        assertFalse(StatusNotifier.becameApproved("Deployed", "Approved"));
        assertFalse(StatusNotifier.becameApproved("Completed", "Approved"));
        assertFalse(StatusNotifier.becameApproved("For Approval", "Deployed"));
    }

    @Test
    void assignmentNamesCompanyAndDepartment() {
        Note n = StatusNotifier.assignmentNote(null, 5L, "Acme Corp", "HR");
        assertEquals("You were assigned to Acme Corp", n.title());
        assertEquals("Department: HR.", n.message());
    }

    @Test
    void placeholderDepartmentIsLeftOut() {
        assertNull(StatusNotifier.assignmentNote(null, 5L, "Acme Corp", "N/A").message());
        assertNull(StatusNotifier.assignmentNote(null, 5L, "Acme Corp", null).message());
    }

    @Test
    void transferSaysMoved() {
        assertEquals("You were moved to Beta Inc", StatusNotifier.assignmentNote(4L, 5L, "Beta Inc", "IT").title());
    }

    @Test
    void noAssignmentNoticeWhenSameOrRemoved() {
        assertNull(StatusNotifier.assignmentNote(5L, 5L, "Acme", "HR"));
        assertNull(StatusNotifier.assignmentNote(5L, null, null, null));
    }
}
