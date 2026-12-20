package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email;

import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DigestItem;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ReportData;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.Signal;

import java.util.List;

final class DigestSubjectBuilder {

    private static final int SUBJECT_PREVIEW_BUDGET = 70;

    private DigestSubjectBuilder() {
    }

    /**
     * Subject line for one edition. The reader should be able to decide "now or tonight?" from the
     * inbox list alone, so the subject leads with a marker earned by the report's own signals and
     * then reuses {@code email_preview} — text the model already writes for the preheader.
     *
     * <p>Every rule here is deterministic: no model call, no clickbait, and the same report always
     * yields the same subject. A {@code null} report, or one whose preview is blank, degrades to the
     * plain dated subject rather than shipping an empty marker line.
     */
    static String buildSubject(ReportData report, boolean thin, String today) {
        if (thin) {
            return "📡 PulseDigest — cicho w tym tygodniu · " + today;
        }
        if (report == null || report.emailPreview() == null || report.emailPreview().isBlank()) {
            return "📡 PulseDigest " + today;
        }
        return subjectMarker(report) + " " + truncateOnWordBoundary(report.emailPreview().strip())
                + " · " + today;
    }

    private static String subjectMarker(ReportData report) {
        List<Signal> signals = report.signals() != null ? report.signals() : List.of();
        if (signals.stream().anyMatch(Signal::isCriticalTrend)) {
            return "🔴";
        }
        List<DigestItem> items = report.items() != null ? report.items() : List.of();
        if (items.stream().anyMatch(i -> i.score() >= DigestLayout.MUST_KNOW_THRESHOLD)) {
            return "⚡";
        }
        return "📡";
    }

    // Gmail and Apple Mail cut the subject around 70–80 chars; cutting mid-word reads as a bug, so
    // we back off to the last space before the budget and mark the elision.
    private static String truncateOnWordBoundary(String preview) {
        if (preview.length() <= SUBJECT_PREVIEW_BUDGET) {
            return preview;
        }
        String clipped = preview.substring(0, SUBJECT_PREVIEW_BUDGET);
        int lastSpace = clipped.lastIndexOf(' ');
        if (lastSpace > 0) {
            clipped = clipped.substring(0, lastSpace);
        }
        return stripTrailingSeparators(clipped) + "…";
    }

    // A `$`-anchored regex is retried from every index, so trimming the tail with one costs O(n²)
    // on a separator-heavy string. Walking backwards once says the same thing in linear time.
    private static String stripTrailingSeparators(String text) {
        int end = text.length();
        while (end > 0 && isSubjectSeparator(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(0, end);
    }

    private static boolean isSubjectSeparator(char character) {
        return Character.isWhitespace(character) || character == ',' || character == ';' || character == '·';
    }

}
