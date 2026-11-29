package com.iodev.practicum.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Limit ng bukas na stream bawat user, at pagbilang. */
class EventHubTest {

    private final EventHub hub = new EventHub();

    @AfterEach
    void close() {
        hub.shutdown();
    }

    @Test
    void capsStreamsPerUser() {
        for (int i = 0; i < EventHub.MAX_PER_USER + 2; i++) assertNotNull(hub.open("juan@ucu.edu.ph"));
        assertEquals(EventHub.MAX_PER_USER, hub.openCount("juan@ucu.edu.ph"));
        assertEquals(EventHub.MAX_PER_USER, hub.openCount());
    }

    @Test
    void ownerIsCaseInsensitive() {
        hub.open("Juan@UCU.edu.ph");
        hub.open(" juan@ucu.edu.ph ");
        assertEquals(2, hub.openCount("JUAN@ucu.edu.ph"));
    }

    @Test
    void blankOwnerGetsNoStream() {
        assertNull(hub.open(" "));
        assertNull(hub.open(null));
        assertEquals(0, hub.openCount());
    }

    @Test
    void publishToUnknownOrClosedUserNeverThrows() {
        hub.open("a@ucu.edu.ph");
        assertDoesNotThrow(() -> hub.publish("nobody@ucu.edu.ph", "{}"));
        assertDoesNotThrow(() -> hub.publish("a@ucu.edu.ph", "{\"type\":\"notifications\"}"));
    }
}
