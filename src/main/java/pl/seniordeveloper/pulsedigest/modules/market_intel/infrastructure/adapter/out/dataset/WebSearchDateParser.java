package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.dataset;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses publication timestamps returned by Tavily and Gemini Search Grounding into {@link Instant}.
 */
final class WebSearchDateParser {

    private static final Pattern ISO_DATE_IN_TEXT = Pattern.compile("\\b(20\\d{2}-\\d{2}-\\d{2})\\b");

    private WebSearchDateParser() {
    }

    static Instant parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.strip();
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException _) {
            // Try offset datetime, RFC-1123 HTTP date, or plain calendar date below.
        }
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException _) {
            // Try RFC-1123 HTTP date below.
        }
        try {
            return OffsetDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        } catch (DateTimeParseException _) {
            // Try plain YYYY-MM-DD date below.
        }
        try {
            return LocalDate.parse(value).atStartOfDay(ZoneOffset.UTC).toInstant();
        } catch (DateTimeParseException _) {
            return null;
        }
    }

    static Instant extractIsoDateFromText(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Matcher matcher = ISO_DATE_IN_TEXT.matcher(text);
        if (!matcher.find()) {
            return null;
        }
        return parse(matcher.group(1));
    }
}
