package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.content;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;

/** Parses ISO-8601 instant, offset datetime, or calendar date strings into {@link Instant}. */
final class PublishedDateParser {

    private PublishedDateParser() {
    }

    static Instant parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.strip();
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException _) {
            // Try offset datetime or plain calendar date below.
        }
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException _) {
            // Try plain YYYY-MM-DD date below.
        }
        try {
            return LocalDate.parse(value).atStartOfDay(ZoneOffset.UTC).toInstant();
        } catch (DateTimeParseException _) {
            return null;
        }
    }
}
