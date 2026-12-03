package pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * The idempotency key of one mail send: Resend's per-send {@code Idempotency-Key}.
 *
 * <p>Resend keeps a key for 24 h. Within that window a second send carrying the same key is refused
 * instead of delivered again, so a digest, a failure alert or a retrospective is sent at most once
 * per key even when a retry or a rerun repeats the call. The key is never serialised; it travels to
 * the mail port as a plain value.
 *
 * @param value the key text: not blank, at most 256 characters
 */
public record DeliveryKey(String value) {

    private static final int MAX_LENGTH = 256;
    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    public DeliveryKey {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("delivery key must not be null or blank");
        }
        if (value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("delivery key must be at most " + MAX_LENGTH + " characters");
        }
    }

    /** The key of one edition's digest: {@code <edition>/digest}. */
    public static DeliveryKey digest(LocalDate edition) {
        return new DeliveryKey(ISO_DATE.format(edition) + "/digest");
    }

    /**
     * The key of one failure alert: {@code <edition>/alert/<jobId>}.
     *
     * @throws IllegalArgumentException when {@code jobId} is null or blank
     */
    public static DeliveryKey failureAlert(LocalDate edition, String jobId) {
        if (jobId == null || jobId.isBlank()) {
            throw new IllegalArgumentException("failure alert key needs the run's job id");
        }
        return new DeliveryKey(ISO_DATE.format(edition) + "/alert/" + jobId);
    }

    /** The key of one retrospective: {@code <from>..<to>/retrospective}. */
    public static DeliveryKey retrospective(LocalDate from, LocalDate to) {
        return new DeliveryKey(ISO_DATE.format(from) + ".." + ISO_DATE.format(to) + "/retrospective");
    }
}
