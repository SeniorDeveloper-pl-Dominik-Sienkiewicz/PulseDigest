package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email;

import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.StackVulnerability;

import java.util.List;

import static pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email
        .EmailFormatting.escapeHtml;
import static pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email
        .EmailFormatting.safeHref;
import static pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email
        .PlainTextFormatting.block;
import static pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email
        .PlainTextFormatting.heading;
import static pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email
        .PlainTextFormatting.wrap;

/**
 * Deterministic HTML and plain-text renderer for vulnerabilities and patch versions affecting the
 * reader's own stack.
 */
final class StackSecurityRadarBuilder {

    private static final String INDENT = "   ";

    private StackSecurityRadarBuilder() {
    }

    static String buildStackSecuritySection(List<StackVulnerability> vulnerabilities) {
        if (vulnerabilities == null || vulnerabilities.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("<div style=\"padding:20px 28px;background:#fef2f2;"
                + "border-bottom:1px solid #fecaca;border-left:4px solid #dc2626\">");
        sb.append("<h2 style=\"color:#991b1b;font-size:15px;margin:0 0 10px\">")
                .append("&#128737;&#65039; Zagro\u017cenia i \u0142atki w Twoim stosie</h2>");
        sb.append("<ul style=\"margin:0;padding:0;list-style:none\">");
        for (StackVulnerability vuln : vulnerabilities) {
            String pkgLabel = vuln.currentVersion().isBlank()
                    ? vuln.packageName()
                    : vuln.packageName() + "@" + vuln.currentVersion();
            sb.append("<li style=\"margin-bottom:10px;font-size:14px\">")
                    .append("<span style=\"font-size:12px;color:").append(severityColor(vuln.severity()))
                    .append("\"><strong>").append(escapeHtml(vuln.severity())).append("</strong></span> ")
                    .append("<span style=\"font-weight:600;color:#7f1d1d\">")
                    .append(escapeHtml(pkgLabel)).append("</span>")
                    .append(" <span style=\"color:#4b5563;font-size:12px\">(")
                    .append(escapeHtml(vuln.ecosystem())).append(") &middot; ")
                    .append(renderIdLink(vuln))
                    .append("</span>");
            if (vuln.hasFix()) {
                sb.append("<div style=\"font-size:12px;margin-top:2px;color:#166534\">")
                        .append("\u0141atka: zaktualizuj do <strong>")
                        .append(escapeHtml(vuln.fixedVersion())).append("</strong></div>");
            } else {
                sb.append("<div style=\"font-size:12px;margin-top:2px;color:#4b5563\">")
                        .append("Brak podanej wersji naprawczej &mdash; sprawd\u017a advisory</div>");
            }
            if (!vuln.summary().isBlank()) {
                sb.append("<div style=\"font-size:12px;margin-top:2px;color:#374151\">")
                        .append(escapeHtml(vuln.summary())).append("</div>");
            }
            sb.append("</li>");
        }
        sb.append("</ul></div>");
        return sb.toString();
    }

    static String buildPlainTextSection(List<StackVulnerability> vulnerabilities) {
        if (vulnerabilities == null || vulnerabilities.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append('\n').append(heading("ZAGRO\u017bENIA I \u0141ATKI W TWOIM STOSIE", '-'));
        int index = 1;
        for (StackVulnerability vuln : vulnerabilities) {
            String pkgLabel = vuln.currentVersion().isBlank()
                    ? vuln.packageName()
                    : vuln.packageName() + "@" + vuln.currentVersion();
            String header = "[" + vuln.severity() + "] " + pkgLabel
                    + " (" + vuln.ecosystem() + ") \u00b7 " + vuln.id();
            sb.append('\n').append(index++).append(". ").append(wrap(header, INDENT)).append('\n');
            if (vuln.hasFix()) {
                sb.append(block("\u0141atka: zaktualizuj do " + vuln.fixedVersion(), INDENT)).append('\n');
            } else {
                sb.append(block("Brak podanej wersji naprawczej \u2014 sprawd\u017a advisory", INDENT))
                        .append('\n');
            }
            if (!vuln.summary().isBlank()) {
                sb.append(block(vuln.summary(), INDENT)).append('\n');
            }
            if (!vuln.referenceUrl().isBlank()) {
                sb.append(INDENT).append(vuln.referenceUrl()).append('\n');
            }
        }
        return sb.toString();
    }

    private static String renderIdLink(StackVulnerability vuln) {
        if (vuln.referenceUrl().isBlank()) {
            return escapeHtml(vuln.id());
        }
        return "<a href=\"" + safeHref(vuln.referenceUrl())
                + "\" style=\"color:#1d4ed8;font-weight:600;text-decoration:none\">"
                + escapeHtml(vuln.id()) + "</a>";
    }

    private static String severityColor(String severity) {
        return switch (severity) {
            case "CRITICAL", "HIGH" -> "#991b1b";
            case "MODERATE", "MEDIUM" -> "#92400e";
            default -> "#374151";
        };
    }
}
