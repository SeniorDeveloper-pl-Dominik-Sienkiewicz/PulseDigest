package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email;

import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ApiAccounts;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DigestItem;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.Signal;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SourceFetchReport;

import java.util.List;
import java.util.stream.Collectors;

import static pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email.EmailFormatting.escapeHtml;
import static pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email.EmailFormatting.safeHref;

final class DigestOverviewBuilder {

    private static final String CLOSE_DIV = "</div>";
    private static final String CLOSE_LIST_DIV = "</ul></div>";
    private static final String CLOSE_LI = "</li>";
    private static final String MIDDOT = " &middot; ";

    private DigestOverviewBuilder() {
    }

    static String buildQuotaBanner(List<SourceFetchReport> exhausted) {
        if (exhausted == null || exhausted.isEmpty()) {
            return "";
        }
        List<String> accounts = exhausted.stream()
                .map(r -> ApiAccounts.label(r.sourceName()))
                .distinct()
                .toList();
        StringBuilder sb = new StringBuilder();
        sb.append("<div style=\"padding:16px 28px;background:#fffbeb;"
                + "border-bottom:1px solid #fde68a;border-left:4px solid #d97706\">");
        sb.append("<h2 style=\"color:#92400e;font-size:15px;margin:0 0 6px\">")
                .append("&#9888;&#65039; Wyczerpane limity API &mdash; doładuj konto, by mieć pełne wyniki</h2>");
        sb.append("<p style=\"margin:0 0 8px;color:#92400e;font-size:13px;line-height:1.5\">")
                .append("Poniższe źródła nie zwróciły danych w tym wydaniu z powodu wyczerpanego limitu/kredytów. ")
                .append("Digest jest niepełny do czasu doładowania.</p>");
        sb.append("<ul style=\"margin:0;padding-left:20px;color:#78350f;font-size:13px;line-height:1.7\">");
        for (String account : accounts) {
            sb.append("<li><strong>").append(escapeHtml(account)).append("</strong></li>");
        }
        sb.append(CLOSE_LIST_DIV);
        return sb.toString();
    }

    static String buildEditorialSection(String editorial) {
        if (editorial == null || editorial.isBlank()) {
            return "";
        }
        return "<div style=\"padding:22px 28px;background:#fff;"
                + "border-bottom:1px solid #f1f5f9\">"
                + "<p style=\"margin:0;color:#0f172a;font-size:15px;line-height:1.65;"
                + "font-style:italic\">"
                + escapeHtml(editorial)
                + "</p></div>";
    }

    static String buildInsightsSection(List<String> insights) {
        if (insights.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("<div style=\"padding:20px 28px;background:#eff6ff;"
                + "border-bottom:1px solid #dbeafe\">");
        sb.append("<h2 style=\"color:#1e40af;font-size:15px;margin:0 0 10px\">"
                + "&#128273; Top insights dnia</h2>");
        sb.append("<ul style=\"margin:0;padding-left:20px;color:#1e3a8a;"
                + "font-size:14px;line-height:1.7\">");
        for (String insight : insights) {
            sb.append("<li style=\"margin-bottom:6px\">").append(escapeHtml(insight))
                    .append(CLOSE_LI);
        }
        sb.append(CLOSE_LIST_DIV);
        return sb.toString();
    }

    static String buildCriticalTrendsSection(List<DigestStory> stories, boolean explainsScores) {
        if (stories.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("<div style=\"padding:20px 28px;background:#fff1f2;"
                + "border-bottom:1px solid #fecdd3;border-left:4px solid #dc2626\">");
        sb.append("<h2 style=\"color:#b91c1c;font-size:15px;margin:0 0 10px\">")
                .append("&#128308; Krytyczne trendy &mdash; potwierdzenie w 3+ typach &#378;r&oacute;de&#322;</h2>");
        sb.append("<ul style=\"margin:0;padding:0;list-style:none\">");
        for (DigestStory story : stories) {
            DigestItem it = story.lead();
            Signal signal = story.signal();
            String domainLabel = signal == null || signal.sourceDomains().isEmpty() ? ""
                    : " <span style=\"color:#9f1239;font-size:11px;font-weight:600\">"
                    + "[" + signal.sourceDomains().stream()
                            .map(d -> escapeHtml(d.name()))
                            .collect(Collectors.joining(MIDDOT))
                    + "]</span>";
            String details = DigestHighlightBuilder.structuredDetails(it, "#991b1b", "#9f1239", "12px");
            String sourceLine = (it.source() != null && !it.source().isBlank())
                    ? "<div style=\"color:#991b1b;font-size:12px;margin-top:2px\">&mdash; "
                      + escapeHtml(it.source()) + CLOSE_DIV
                    : "";
            sb.append("<li style=\"margin-bottom:10px\">")
                    .append("<a href=\"").append(safeHref(it.url()))
                    .append("\" style=\"color:#b91c1c;font-weight:600;text-decoration:none;font-size:14px\">")
                    .append(escapeHtml(it.title())).append("</a>")
                    .append(domainLabel)
                    .append(DigestHighlightBuilder.epistemicTag(it, "#9f1239"))
                    .append(StackMarkerBuilder.buildStackMarker(story))
                    .append(details)
                    .append(sourceLine)
                    .append(EmailFormatting.confirmationLine(story.corroborations(), "#9f1239"))
                    .append(TrendBadgeBuilder.buildRecurrenceBadge(signal))
                    .append(explainsScores ? ScoreExplanationBuilder.buildWhyYouSeeThis(signal) : "")
                    .append(CLOSE_LI);
        }
        sb.append(CLOSE_LIST_DIV);
        return sb.toString();
    }

}
