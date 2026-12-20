package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import java.math.BigDecimal;

import pl.seniordeveloper.pulsedigest.modules.market_intel.application.EditionExportInsights.Data;

/** PUL-34: a portable report without scripts, external resources or credentials. */
final class EditorialReportBuilder {
    private EditorialReportBuilder() {
    }

    static String render(Data data, String quality, String sources, String replay) {
        final var out = new StringBuilder("""
                <!doctype html>
                <html lang="pl"><head><meta charset="utf-8">
                <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>PulseDigest · Przegląd wydań</title>
                <style>
                body{max-width:60rem;margin:auto;padding:2rem;color:#153646;background:#f2f7fa;font:1rem/1.6 system-ui}
                h1,h2{line-height:1.2}h2{margin-top:2rem;color:#056663}
                section,pre{background:white;border-radius:.6rem;overflow:auto;padding:1rem}
                table{width:100%;border-collapse:collapse;text-align:left;font-variant-numeric:tabular-nums}
                th,td{padding:.45rem .7rem;border-bottom:1px solid #d5e0e5}td{white-space:nowrap}
                </style></head><body>
                <header>PulseDigest · Analiza lokalna<h1>Przegląd wydań</h1></header>
                <p>NA oznacza brak danych lub brak podstaw do obliczenia wskaźnika.</p>
                <h2>Koszty AI</h2>
                <section><table><thead><tr><th>Data UTC<th>Wydanie<th>Konfiguracja<th>Status<th>Koszt</thead><tbody>
                """);
        long cents = 0;
        int known = 0;
        for (var edition : data.editions()) {
            if (edition.cents() >= 0) {
                known++;
                cents += edition.cents();
            }
            out.append("<tr><td>").append(edition.date()).append("<td>").append(escape(edition.alias()))
                    .append("<td>").append(escape(edition.config())).append("<td>").append(escape(edition.status()))
                    .append("<td>").append(edition.cents() < 0 ? "NA" : usd(edition.cents()));
        }
        out.append("</table><p>Znane koszty dla ").append(known).append(" z ").append(data.editions().size())
                .append(" wydań · ").append(known == 0 ? "NA" : usd(cents)).append("</p></section>");
        out.append("<h2>Jakość wydań i konfiguracji</h2>");
        table(out, quality, "Grupa", "Alias", "Dostarczone / planowane", "Pozytywne / głosy", "Poprawne / oczekiwane");
        out.append("<h2>Źródła</h2>");
        table(out, sources, "Grupa", "Alias", "Pozytywne / głosy", "Potwierdzone / ocenione");
        out.append("<h2>Symulacja historyczna</h2><p>Wydanie i liczba pozycji. Kolejność do pięciu tematów w profilu ")
                .append("zrównoważonym (balanced) i nastawionym na przydatność (useful).</p><pre>")
                .append(escape(replay)).append("</pre></body></html>");
        return out.toString();
    }

    private static String usd(long cents) {
        return BigDecimal.valueOf(cents, 2).toPlainString() + " USD";
    }

    private static void table(StringBuilder out, String rows, String... columns) {
        if (rows.isEmpty()) {
            out.append("<p>NA</p>");
            return;
        }
        out.append("<section><table><thead><tr>");
        for (String column : columns) {
            out.append("<th>").append(column);
        }
        out.append("</thead><tbody>");
        rows.lines().forEach(row -> {
            out.append("<tr>");
            for (String cell : row.split(" ")) {
                out.append("<td>").append(escape(cell));
            }
        });
        out.append("</table></section>");
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
