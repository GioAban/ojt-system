package com.iodev.practicum.service;

/**
 * Batch 24: pagbabago sa semester na naka-archive (o nire-reset). Ginagawang 409 {code, message} ng ApiErrorAdvice
 * at ng ArchivedSemesterGate, para pareho ang sagot saan man ito nahuli.
 */
public class SemesterArchivedException extends RuntimeException {

    public static final String CODE = "SEMESTER_ARCHIVED";
    public static final String MESSAGE = "This semester is archived. You can view and export its records, "
            + "but you can't change them.";

    private final String code;

    public SemesterArchivedException() {
        this(CODE, MESSAGE);
    }

    public SemesterArchivedException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
