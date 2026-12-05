package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email;

import org.junit.jupiter.api.Test;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DigestItem;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ReportData;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.Signal;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SignalRank;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SourceDomain;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.ThinWeekProperties;
import pl.seniordeveloper.pulsedigest.testing.TestModels;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PlainTextDigestBuilderTest {

    private final PlainTextDigestBuilder builder = new PlainTextDigestBuilder(new ThinWeekProperties(false, 3));

    @Test
    void rendersFaktSygnalAkcjaAndEpistemicTagInCriticalAndMustKnowWrappedTo78Columns() {
        DigestItem critical = new DigestItem(
                "Critical regulatory change", "https://example.com/critical", "RSS/Prawo",
                "Regulatory/PL-EU", "OPINION", 9, 120,
                "300 firm objetych nowym obowiazkiem raportowania incydentow w ciagu 24 godzin od wykrycia.",
                null, "dora-critical",
                "Potencjalna luka B2B w automatyzacji zgloszen do KNF.",
                "Przejrzyj wymagania raportowe w projekcie fintech.",
                true);
        DigestItem mustKnow = TestModels.digestItem(
                "Legacy must-know item", "https://example.com/must-know", "GitHub",
                "Java/JVM", "RELEASE", 8, 80,
                "Java 27 przyspiesza start o 15%.",
                "Sprawdz kompatybilnosc bibliotek przed aktualizacja.");
        List<Signal> signals = List.of(
                TestModels.signal(critical, SignalRank.CRITICAL, 130,
                        List.of(SourceDomain.SCIENCE, SourceDomain.CODE, SourceDomain.BUSINESS)),
                TestModels.signal(mustKnow, SignalRank.STRONG, 90, List.of(SourceDomain.CODE)));
        ReportData report = TestModels.reportData("Preview", "Editorial", List.of(),
                List.of(critical, mustKnow), signals);

        String text = builder.buildText(report, null);

        assertThat(text)
                .contains("[z pełnej treści]")
                .contains("Fakt: 300 firm")
                .contains("Sygnał [wniosek]: Potencjalna luka B2B")
                .contains("Akcja: Przejrzyj wymagania raportowe")
                .contains("[ze snippetu]")
                .contains("Fakt: Java 27 przyspiesza start o 15%.")
                .contains("Akcja: Sprawdz kompatybilnosc bibliotek przed aktualizacja.");
        assertThat(text.lines().filter(line -> line.length() > 78 && !line.contains("http")).toList())
                .isEmpty();
    }
}
