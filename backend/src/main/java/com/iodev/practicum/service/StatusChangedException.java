package com.iodev.practicum.service;

/**
 * Batch 30: sabay na binago ang status ng iisang gawain (hal. nag-unsubmit ang student habang chine-check ito ng
 * coordinator). Isa lang ang nananalo; ang natalo ay 409 {"code":"STATUS_CHANGED","message"} at walang nababago.
 */
public class StatusChangedException extends RuntimeException {

    public static final String CODE = "STATUS_CHANGED";

    public StatusChangedException(String message) {
        super(message);
    }
}
