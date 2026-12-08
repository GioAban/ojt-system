package com.iodev.practicum.dto;

/** Batch 16: mga request ng sariling account ng student (dating nasa RegistrationDtos) */
public final class StudentAccountDtos {

    private StudentAccountDtos() {}

    /** "Sign in with Google" sa login page */
    public record GoogleSignInRequest(String credential, String nonce) {}

    /** Mga field na kinukumpleto ng student sa sariling Profile */
    public record CompleteProfileRequest(
            String contact,
            String birthday,
            String address,
            String parent,
            String guardian,
            /* Batch 29: bahagi-bahaging address; null = ang "address" na teksto (hindi binago = iniiwan) */
            com.iodev.practicum.service.AddressRules.Input addressParts) {}
}
