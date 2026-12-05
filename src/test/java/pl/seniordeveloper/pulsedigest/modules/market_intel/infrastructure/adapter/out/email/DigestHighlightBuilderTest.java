package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email;

import org.junit.jupiter.api.Test;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.SectionsPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DigestItem;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ReportData;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.Signal;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SignalRank;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SourceDomain;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.FeedbackProperties;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.ThinWeekProperties;
import pl.seniordeveloper.pulsedigest.testing.TestModels;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DigestHighlightBuilderTest {

    private final ReportEmailBuilder builder = new ReportEmailBuilder(
            new FeedbackProperties(false, 30, "", ""),
            new ThinWeekProperties(false, 3),
            new SectionsPolicy(Set.of()));

    @Test
    void mustKnowRendersFaktSygnalAkcjaAndVerifiedEpistemicTag() {
        DigestItem item = new DigestItem(
                "DORA ICT incident reporting", "https://example.com/dora", "RSS/Prawo",
                "Regulatory/PL-EU", "OPINION", 8, 100,
                "100% podmiotow finansowych w UE musi raportowac incydenty ICT w 24h.",
                null, "dora-reporting",
                "Luka produktowa B2B dla polskich fintechow bez modulu DORA.",
                "Zweryfikuj wymagania KNF dla obecnych klientow.",
                true);
        ReportData report = TestModels.reportData("Preview", "Lead", List.of(),
                List.of(item), List.of(TestModels.signal(item, SignalRank.STRONG, 90, List.of(SourceDomain.BUSINESS))));

        String html = builder.buildHtml(report, null);

        assertThat(html)
                .contains("[z pełnej treści]")
                .contains("Fakt:")
                .contains("100% podmiotow finansowych w UE musi raportowac incydenty ICT w 24h.")
                .contains("Sygnał [wniosek]:")
                .contains("Luka produktowa B2B dla polskich fintechow bez modulu DORA.")
                .contains("Akcja:")
                .contains("Zweryfikuj wymagania KNF dla obecnych klientow.");
    }

    @Test
    void mustKnowFallsBackToWhyItMattersAndSnippetTagForHistoricalItems() {
        DigestItem legacy = TestModels.digestItem(
                "Legacy Spring Boot release", "https://example.com/legacy", "GitHub Releases",
                "Java/JVM", "RELEASE", 8, 50,
                "Spring Boot 4.1 zmniejsza zuzycie pamieci o 20%.",
                "Zaktualizuj zaleznosc w serwisach produkcyjnych.");
        ReportData report = TestModels.reportData("Preview", "Lead", List.of(),
                List.of(legacy), List.of(TestModels.signal(legacy, SignalRank.STRONG, 80, List.of(SourceDomain.CODE))));

        String html = builder.buildHtml(report, null);

        assertThat(html)
                .contains("[ze snippetu]")
                .contains("Fakt:")
                .contains("Spring Boot 4.1 zmniejsza zuzycie pamieci o 20%.")
                .doesNotContain("Sygnał [wniosek]:")
                .contains("Akcja:")
                .contains("Zaktualizuj zaleznosc w serwisach produkcyjnych.");
    }

    @Test
    void criticalTrendsRenderFaktSygnalAkcjaAndEpistemicTag() {
        DigestItem criticalItem = new DigestItem(
                "EU AI Act high-risk deadlines", "https://example.com/ai-act", "RSS/EDPB",
                "Regulatory/PL-EU", "OPINION", 9, 150,
                "12 miesiecy zostalo na wdrozenie rejestrow dla systemow wysokiego ryzyka.",
                null, "eu-ai-act-deadlines",
                "Rosnie popyt B2B na audyt zgodnosci AI.",
                "Brak akcji — tylko obserwacja",
                false);
        Signal signal = TestModels.signal(criticalItem, SignalRank.CRITICAL, 130,
                List.of(SourceDomain.SCIENCE, SourceDomain.CODE, SourceDomain.BUSINESS));
        ReportData report = TestModels.reportData("Preview", "Lead", List.of(),
                List.of(criticalItem), List.of(signal));

        String html = builder.buildHtml(report, null);

        assertThat(html)
                .contains("Krytyczne trendy")
                .contains("[ze snippetu]")
                .contains("Fakt:")
                .contains("Sygnał [wniosek]:")
                .contains("Akcja:")
                .contains("Brak akcji — tylko obserwacja");
    }
}
