package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email;

import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.RegulatoryRadarPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.RegulatoryDeadline;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

import static pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email
        .EmailFormatting.escapeHtml;
import static pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email
        .PlainTextFormatting.block;
import static pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email
        .PlainTextFormatting.heading;
import static pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email
        .PlainTextFormatting.wrap;

/**
 * Deterministic HTML and plain-text renderer for upcoming and recently effective regulatory
 * deadlines.
 */
final class RegulatoryRadarBuilder {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final String INDENT = "   ";

    private RegulatoryRadarBuilder() {
    }

    static String buildRegulatoryRadarSection(List<RegulatoryDeadline> deadlines, LocalDate today) {
        if (deadlines == null || deadlines.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("<div style=\"padding:20px 28px;background:#fffbeb;"
                + "border-bottom:1px solid #fde68a;border-left:4px solid #b45309\">");
        sb.append("<h2 style=\"color:#92400e;font-size:15px;margin:0 0 4px\">")
                .append("&#9878;&#65039; Nadchodz\u0105ce terminy regulacyjne</h2>");
        sb.append(buildHtmlProvenanceLine(deadlines, today));
        sb.append("<ul style=\"margin:0;padding:0;list-style:none\">");
        for (RegulatoryDeadline deadline : deadlines) {
            String timingColor = deadline.isPast(today) ? "#b91c1c" : "#92400e";
            sb.append("<li style=\"margin-bottom:10px;font-size:14px\">")
                    .append("<span style=\"font-weight:600;color:#78350f\">")
                    .append(escapeHtml(deadline.name())).append("</span>")
                    .append(" <span style=\"color:#78350f;font-size:12px\">[")
                    .append(escapeHtml(deadline.regulation())).append("]</span>")
                    .append("<div style=\"font-size:12px;margin-top:2px;color:")
                    .append(timingColor).append("\">")
                    .append(describeHtml(deadline, today))
                    .append("</div>")
                    .append("<div style=\"font-size:12px;margin-top:2px;color:#4b5563\">")
                    .append(escapeHtml(deadline.impact()))
                    .append("</div></li>");
        }
        sb.append("</ul></div>");
        return sb.toString();
    }

    static String buildPlainTextSection(List<RegulatoryDeadline> deadlines, LocalDate today) {
        if (deadlines == null || deadlines.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append('\n').append(heading("NADCHODZ\u0104CE TERMINY REGULACYJNE", '-'));
        sb.append(wrap(buildPlainProvenanceLine(deadlines, today), "")).append('\n');
        int index = 1;
        for (RegulatoryDeadline deadline : deadlines) {
            sb.append('\n').append(index++).append(". ")
                    .append(wrap(deadline.name() + " [" + deadline.regulation() + "]", INDENT))
                    .append('\n');
            sb.append(block(describePlain(deadline, today), INDENT)).append('\n');
            if (deadline.impact() != null && !deadline.impact().isBlank()) {
                sb.append(block(deadline.impact(), INDENT)).append('\n');
            }
        }
        return sb.toString();
    }

    private static String buildHtmlProvenanceLine(List<RegulatoryDeadline> deadlines, LocalDate today) {
        LocalDate validAsOf = oldestValidAsOf(deadlines);
        if (validAsOf == null) {
            return "<p style=\"color:#b91c1c;font-size:11px;margin:0 0 10px\">"
                    + "Tabela termin\u00f3w bez oznaczenia aktualno\u015bci &mdash; zweryfikuj przed dzia\u0142aniem.</p>";
        }
        boolean stale = ChronoUnit.DAYS.between(validAsOf, today) > RegulatoryRadarPolicy.STALE_AFTER_DAYS;
        return "<p style=\"color:" + (stale ? "#b91c1c;font-weight:600" : "#78350f")
                + ";font-size:11px;margin:0 0 10px\">"
                + "Tabela sprawdzona " + validAsOf.format(DATE)
                + (stale
                        ? " &mdash; ponad " + RegulatoryRadarPolicy.STALE_AFTER_DAYS
                                + " dni temu, daty mog\u0142y si\u0119 zmieni\u0107."
                        : ".")
                + "</p>";
    }

    private static String buildPlainProvenanceLine(List<RegulatoryDeadline> deadlines, LocalDate today) {
        LocalDate validAsOf = oldestValidAsOf(deadlines);
        if (validAsOf == null) {
            return "Tabela termin\u00f3w bez oznaczenia aktualno\u015bci \u2014 zweryfikuj przed dzia\u0142aniem.";
        }
        boolean stale = ChronoUnit.DAYS.between(validAsOf, today) > RegulatoryRadarPolicy.STALE_AFTER_DAYS;
        return "Tabela sprawdzona " + validAsOf.format(DATE)
                + (stale
                        ? " \u2014 ponad " + RegulatoryRadarPolicy.STALE_AFTER_DAYS
                                + " dni temu, daty mog\u0142y si\u0119 zmieni\u0107."
                        : ".");
    }

    private static LocalDate oldestValidAsOf(List<RegulatoryDeadline> deadlines) {
        return deadlines.stream()
                .map(RegulatoryDeadline::validAsOf)
                .filter(Objects::nonNull)
                .min(LocalDate::compareTo)
                .orElse(null);
    }

    private static String describeHtml(RegulatoryDeadline deadline, LocalDate today) {
        return describe(deadline, today, " &mdash; ");
    }

    private static String describePlain(RegulatoryDeadline deadline, LocalDate today) {
        return describe(deadline, today, " \u2014 ");
    }

    private static String describe(RegulatoryDeadline deadline, LocalDate today, String dash) {
        if (deadline.isPast(today)) {
            long days = deadline.daysPast(today);
            return "wesz\u0142o w \u017cycie " + deadline.date().format(DATE)
                    + " (" + days + " " + dayWord(days) + " temu)";
        }
        long months = deadline.monthsUntil(today);
        String when = months < 1
                ? "w tym miesi\u0105cu"
                : "za " + months + " " + monthWord(months);
        return "obowi\u0105zuje od " + deadline.date().format(DATE) + dash + when;
    }

    private static String dayWord(long days) {
        return days == 1 ? "dzie\u0144" : "dni";
    }

    private static String monthWord(long months) {
        if (months == 1) {
            return "miesi\u0105c";
        }
        long lastTwo = months % 100;
        long last = months % 10;
        boolean few = last >= 2 && last <= 4 && (lastTwo < 12 || lastTwo > 14);
        return few ? "miesi\u0105ce" : "miesi\u0119cy";
    }
}
