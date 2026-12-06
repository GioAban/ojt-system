package com.iodev.practicum.util;

import com.iodev.practicum.model.Coordinator;

/** Batch 16: pangalan ng college ng coordinator para sa email (dating RegistrationService.collegeOf) */
public final class CollegeNames {

    private CollegeNames() {}

    /** null = ang default na pangalan sa email */
    public static String of(Coordinator c) {
        try {
            if (c == null || c.getProgram() == null || c.getProgram().getCollege() == null) return null;
            return c.getProgram().getCollege().getName();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
