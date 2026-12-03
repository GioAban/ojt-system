package com.iodev.practicum.dto;

import java.util.List;

/** Pagpaparehistro ng student gamit ang link, at ang pag-verify ng coordinator */
public final class RegistrationDtos {

    private RegistrationDtos() {}

    /** Galing sa public na form. website = honeypot (dapat walang laman) */
    public record RegisterRequest(
            String token,
            String studentNumber,
            String lastname,
            String firstname,
            String middleInitial,
            String year,
            String gender,
            String email,
            String password,
            String confirmPassword,
            Boolean privacyAccepted,
            String website,
            /* Galing sa "Continue with Google" (Batch 10): kapag meron, ang email ay galing sa ticket at walang password */
            String googleTicket) {}

    /** "Continue with Google" sa registration page: link token, Google ID token at ang nonce na galing sa amin */
    public record GoogleStartRequest(String token, String credential, String nonce) {}

    /** "Sign in with Google" sa login page */
    public record GoogleSignInRequest(String credential, String nonce) {}

    /** Isang row sa Pending registrations tab */
    public record RegistrationRow(
            Long id,
            String studentNumber,
            String lastname,
            String firstname,
            String middleInitial,
            String year,
            String gender,
            String course,
            String email,
            String status,
            String rejectReason,
            String createdAt,
            String decidedAt,
            /* Na-verify ng student ang email (false sa mga registration bago nagkaroon ng email) */
            boolean emailVerified,
            /* Kailan huling naipadala ang verification link; null = wala */
            String linkSentAt,
            /* Ang Student na nagawa (para sa Revoke) */
            Long studentId,
            /* Kailan vine-verify ng coordinator ang email nang mano-mano; null = hindi */
            String manuallyVerifiedAt,
            /* PASSWORD o GOOGLE (Batch 10) */
            String provider,
            /* Batch 14: ang record na iuugnay (Not registered na may parehong Student ID); null = wala */
            Long linkStudentId,
            /* strong | weak | null (hindi pa napatunayan ang email) */
            String linkMatch) {}

    /** Batch 14: isang field sa paghahambing ng record at ng registration */
    public record CompareField(String label, String record, String registration, boolean differs) {}

    /** Batch 14: side-by-side bago ang "Verify and link" (para lang sa coordinator) */
    public record LinkCompare(Long registrationId, Long studentId, String recordAddedAt, String registeredAt,
                              String match, boolean emailVerified, List<CompareField> fields) {}

    /** Isang pahina ng Registrations tab; counts = bilang kada grupo (EMAIL, APPROVAL, CREATED, CLOSED) */
    public record RegistrationPage(List<RegistrationRow> items, long total, int page, int size,
                                   java.util.Map<String, Long> counts) {}

    /** Pagwawasto ng coordinator bago i-verify; null = huwag galawin. Ang email ay sa hindi pa verified lang. */
    public record RegistrationEdit(
            String studentNumber,
            String lastname,
            String firstname,
            String middleInitial,
            String year,
            String gender,
            String course,
            String email) {}

    /** Sagot ng "Resend link" ng coordinator */
    public record ResendResult(boolean sent, String message) {}

    public record RejectRequest(String reason) {}

    public record BulkIds(List<Long> ids) {}

    public record BulkRejectRequest(List<Long> ids, String reason) {}

    /**
     * Resulta ng isang id sa bulk: ok + bagong status, o ang dahilan kung bakit hindi.
     * emailSent: para sa mano-manong verify (null = walang email na kailangan).
     */
    public record BulkItem(Long id, String name, boolean ok, String status, String reason, Boolean emailSent) {}

    /**
     * done = nagawa, skipped = hindi nagawa, problems = "Pangalan: dahilan" (para sa lumang UI),
     * results = bawat id (walang nilalaktawan nang tahimik), emailsNotSent = ilang "account ready" na email ang pumalya.
     */
    public record BulkResult(int done, int skipped, List<String> problems, List<BulkItem> results, int emailsNotSent) {}

    /** Sagot ng mano-manong verify ng isang registration */
    public record ManualVerifyResult(RegistrationRow row, String result, Boolean emailSent, String message) {}

    /** Mga field na kinukumpleto ng student pagkatapos ma-verify */
    public record CompleteProfileRequest(
            String contact,
            String birthday,
            String address,
            String parent,
            String guardian) {}
}
