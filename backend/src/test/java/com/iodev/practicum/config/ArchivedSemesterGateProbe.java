package com.iodev.practicum.config;

/** Batch 24: para masubok ng test ang allow-list ng ArchivedSemesterGate (package-private) */
public final class ArchivedSemesterGateProbe {
    private ArchivedSemesterGateProbe() {}

    public static boolean allowed(String path) {
        return ArchivedSemesterGate.allowed(path);
    }
}
