package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email;

import org.junit.jupiter.api.Test;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.RegulatoryDeadline;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RegulatoryRadarBuilderTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);

    @Test
    void rendersNothingWhenNoDeadlinesAreDue() {
        assertThat(RegulatoryRadarBuilder.buildRegulatoryRadarSection(List.of(), TODAY)).isEmpty();
        assertThat(RegulatoryRadarBuilder.buildRegulatoryRadarSection(null, TODAY)).isEmpty();
        assertThat(RegulatoryRadarBuilder.buildPlainTextSection(List.of(), TODAY)).isEmpty();
        assertThat(RegulatoryRadarBuilder.buildPlainTextSection(null, TODAY)).isEmpty();
    }

    @Test
    void rendersUpcomingAndRecentlyPassedDeadlinesWithProvenance() {
        List<RegulatoryDeadline> deadlines = List.of(
                new RegulatoryDeadline("Art. 50(2) AI Act", LocalDate.of(2026, 12, 2),
                        "AI Act (UE 2024/1689)", "Oznaczenia treści syntetycznych", TODAY),
                new RegulatoryDeadline("KSeF mikrofirmy", LocalDate.of(2027, 1, 1),
                        "KSeF", "Koniec zwolnienia dla mikroprzedsiębiorców", TODAY));

        String html = RegulatoryRadarBuilder.buildRegulatoryRadarSection(deadlines, TODAY);

        assertThat(html)
                .contains("Nadchodzące terminy regulacyjne")
                .contains("Tabela sprawdzona 05.12.2026.")
                .contains("Art. 50(2) AI Act")
                .contains("AI Act (UE 2024/1689)")
                .contains("weszło w życie 02.12.2026 (3 dni temu)")
                .contains("KSeF mikrofirmy")
                .contains("obowiązuje od 01.01.2027")
                .doesNotContain("<h3");
    }

    @Test
    void shoutsWhenTableIsOlderThan180Days() {
        RegulatoryDeadline stale = new RegulatoryDeadline(
                "CRA reporting", LocalDate.of(2027, 1, 1),
                "CRA", "ENISA 24h reporting", LocalDate.of(2026, 1, 1));

        String html = RegulatoryRadarBuilder.buildRegulatoryRadarSection(List.of(stale), TODAY);

        assertThat(html)
                .contains("Tabela sprawdzona 01.01.2026")
                .contains("ponad 180 dni temu")
                .contains("daty mogły się zmienić");
    }

    @Test
    void escapesHtmlInAllUserControlledFields() {
        RegulatoryDeadline xss = new RegulatoryDeadline(
                "<script>name</script>", LocalDate.of(2027, 1, 1),
                "<img src=x>", "<b>impact</b>", TODAY);

        String html = RegulatoryRadarBuilder.buildRegulatoryRadarSection(List.of(xss), TODAY);

        assertThat(html)
                .doesNotContain("<script>")
                .doesNotContain("<img")
                .contains("&lt;script&gt;name&lt;/script&gt;")
                .contains("&lt;img src=x&gt;");
    }

    @Test
    void plainTextWrapsWithin78Columns() {
        RegulatoryDeadline deadline = new RegulatoryDeadline(
                "Pełna zgodność Cyber Resilience Act oraz znakowanie CE dla produktów cyfrowych",
                LocalDate.of(2027, 3, 15),
                "CRA (UE 2024/2847)",
                "Obowiązkowe wymagania cyberbezpieczeństwa i ocena zgodności przed wprowadzeniem produktu na rynek UE",
                TODAY);

        String text = RegulatoryRadarBuilder.buildPlainTextSection(List.of(deadline), TODAY);

        assertThat(text).contains("NADCHODZĄCE TERMINY REGULACYJNE");
        assertThat(text.lines().filter(line -> line.length() > 78).toList()).isEmpty();
    }
}
