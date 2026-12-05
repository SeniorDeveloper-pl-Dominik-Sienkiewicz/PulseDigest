package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import org.junit.jupiter.api.Test;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.QualityGatePolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DigestItem;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ExtractedArticle;
import pl.seniordeveloper.pulsedigest.testing.TestModels;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class EditionQualityGateServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-05T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final EditionQualityGateService service =
            new EditionQualityGateService(new QualityGatePolicy(7), FIXED_CLOCK);

    @Test
    void dropsItemsWithConfirmedHttp404Or410StatusAndKeepsHttp200AndUnfetched() {
        DigestItem dead404 = item("Dead 404", "https://example.com/404", "Hacker News", "Java/JVM");
        DigestItem dead410 = item("Gone 410", "https://example.com/410", "RSS/InfoQ", "AI/LLM");
        DigestItem alive = item("Alive 200", "https://example.com/200", "Hacker News", "Cloud/DevOps");
        DigestItem unfetched = item("Unfetched", "https://example.com/unfetched", "GitHub", "Java/JVM");

        Map<String, ExtractedArticle> extracted = Map.of(
                "https://example.com/404", new ExtractedArticle("https://example.com/404", "", null, 404, "http"),
                "https://example.com/410", new ExtractedArticle("https://example.com/410", "", null, 410, "http"),
                "https://example.com/200", new ExtractedArticle("https://example.com/200", "Valid body", NOW, 200, "http"));

        List<DigestItem> result = service.apply(List.of(dead404, dead410, alive, unfetched), extracted);

        assertThat(result).containsExactly(alive, unfetched);
    }

    @Test
    void dropsWebSearchItemsWithVerifiedPublishedAtOlderThanLookbackWindow() {
        DigestItem stale = item("Old SEO", "https://example.com/old-seo", "WebSearch/market", "Market/B2B");
        DigestItem fresh = item("Fresh hit", "https://example.com/fresh", "WebSearch/regulatory", "Regulatory/PL-EU");

        Map<String, ExtractedArticle> extracted = Map.of(
                "https://example.com/old-seo", new ExtractedArticle(
                        "https://example.com/old-seo", "Article", Instant.parse("2026-11-20T00:00:00Z"), 200, "http"),
                "https://example.com/fresh", new ExtractedArticle(
                        "https://example.com/fresh", "Article", Instant.parse("2026-12-03T10:00:00Z"), 200, "http"));

        List<DigestItem> result = service.apply(List.of(stale, fresh), extracted);

        assertThat(result).containsExactly(fresh);
    }

    @Test
    void keepsWebSearchItemsWhenPublishedAtIsFreshOrNull() {
        DigestItem unknownDate = item("No date", "https://example.com/nodate", "WebSearch/tech", "AI/LLM");
        DigestItem boundary = item("Boundary", "https://example.com/boundary", "WebSearch/market", "Market/B2B");

        Map<String, ExtractedArticle> extracted = Map.of(
                "https://example.com/nodate", new ExtractedArticle(
                        "https://example.com/nodate", "Article", null, 200, "http"),
                "https://example.com/boundary", new ExtractedArticle(
                        "https://example.com/boundary", "Article", NOW.minusSeconds(7 * 86400L), 200, "http"));

        List<DigestItem> result = service.apply(List.of(unknownDate, boundary), extracted);

        assertThat(result).containsExactly(unknownDate, boundary);
    }

    @Test
    void keepsNonWebSearchSourcesEvenWhenPublishedAtExceedsWebSearchLookback() {
        DigestItem jep = item("JEP 499", "https://bugs.openjdk.org/browse/JDK-1", "OpenJDK JEP", "Java/JVM");

        Map<String, ExtractedArticle> extracted = Map.of(
                "https://bugs.openjdk.org/browse/JDK-1", new ExtractedArticle(
                        "https://bugs.openjdk.org/browse/JDK-1", "JEP text",
                        Instant.parse("2026-11-26T00:00:00Z"), 200, "http"));

        List<DigestItem> result = service.apply(List.of(jep), extracted);

        assertThat(result).containsExactly(jep);
    }

    @Test
    void returnsEmptyOrNullInputUntouched() {
        assertThat(service.apply(List.of(), Map.of())).isEmpty();
        assertThat(service.apply(null, Map.of())).isNull();
    }

    private static DigestItem item(String title, String url, String source, String category) {
        return TestModels.digestItem(title, url, source, category, "NEWS", 8, 50,
                "Concrete summary with 42 metrics.", "why it matters");
    }
}
