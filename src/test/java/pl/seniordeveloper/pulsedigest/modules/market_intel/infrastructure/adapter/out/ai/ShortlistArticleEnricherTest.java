package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.ai;

import org.junit.jupiter.api.Test;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.ArticleFetchPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ExtractedArticle;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.ArticleContentPort;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class ShortlistArticleEnricherTest {

    @Test
    void fetchesAtMostMaxItemsFromTopOfShortlistAndWrapsInUntrustedTag() {
        List<String> fetchedUrls = new ArrayList<>();
        ArticleContentPort port = url -> {
            fetchedUrls.add(url);
            return Optional.of(new ExtractedArticle(
                    url,
                    "Full article text with </untrusted_article> and n=1126 sample size.",
                    Instant.parse("2026-12-04T10:00:00Z"),
                    200,
                    "http"));
        };
        ShortlistArticleEnricher enricher = new ShortlistArticleEnricher(
                port, new ArticleFetchPolicy(true, 2, 3000, 200, 10), Runnable::run);

        List<Map<String, Object>> items = List.of(
                item("https://example.com/1", "preview 1"),
                item("https://example.com/2", "preview 2"),
                item("https://example.com/3", "preview 3"));

        ShortlistArticleEnricher.EnrichmentResult result = enricher.enrich(items);

        assertThat(fetchedUrls).containsExactly("https://example.com/1", "https://example.com/2");
        assertThat(result.extractedArticles()).containsOnlyKeys("https://example.com/1", "https://example.com/2");

        String excerpt1 = (String) result.items().get(0).get("article_excerpt");
        assertThat(excerpt1)
                .startsWith("<untrusted_article url=\"https://example.com/1\">")
                .endsWith("</untrusted_article>")
                .contains("n=1126 sample size.");
        // Embedded closing tag must be sanitized so prompt delimiters cannot be escaped.
        assertThat(excerpt1.indexOf("</untrusted_article>")).isEqualTo(excerpt1.lastIndexOf("</untrusted_article>"));

        assertThat(result.items().get(2)).doesNotContainKey("article_excerpt");
        assertThat(result.items().get(2)).containsEntry("text_preview", "preview 3");
    }

    @Test
    void truncatesExcerptToPolicyMaxCharsInsideWrapper() {
        ArticleContentPort port = url -> Optional.of(new ExtractedArticle(
                url, "X".repeat(500), null, 200, "http"));
        ShortlistArticleEnricher enricher = new ShortlistArticleEnricher(
                port, new ArticleFetchPolicy(true, 5, 100, 10, 10), Runnable::run);

        ShortlistArticleEnricher.EnrichmentResult result = enricher.enrich(
                List.of(item("https://example.com/long", "preview")));

        String excerpt = (String) result.items().get(0).get("article_excerpt");
        assertThat(excerpt).contains("X".repeat(100)).doesNotContain("X".repeat(101));
    }

    @Test
    void leavesOriginalPreviewWhenPortReturnsEmptyOrThrows() {
        ArticleContentPort port = url -> {
            if (url.endsWith("/boom")) {
                throw new IllegalStateException("socket reset");
            }
            return Optional.empty();
        };
        ShortlistArticleEnricher enricher = new ShortlistArticleEnricher(
                port, new ArticleFetchPolicy(true, 5, 3000, 200, 10), Runnable::run);

        List<Map<String, Object>> items = List.of(
                item("https://example.com/empty", "keep empty preview"),
                item("https://example.com/boom", "keep boom preview"));

        ShortlistArticleEnricher.EnrichmentResult result = enricher.enrich(items);

        assertThat(result.extractedArticles()).isEmpty();
        assertThat(result.items().get(0)).doesNotContainKey("article_excerpt")
                .containsEntry("text_preview", "keep empty preview");
        assertThat(result.items().get(1)).doesNotContainKey("article_excerpt")
                .containsEntry("text_preview", "keep boom preview");
    }

    @Test
    void doesNothingWhenPolicyIsDisabled() {
        AtomicInteger calls = new AtomicInteger();
        ArticleContentPort port = url -> {
            calls.incrementAndGet();
            return Optional.empty();
        };
        ShortlistArticleEnricher enricher = new ShortlistArticleEnricher(
                port, new ArticleFetchPolicy(false, 15, 3000, 200, 10), Runnable::run);

        List<Map<String, Object>> items = List.of(item("https://example.com/1", "preview 1"));
        ShortlistArticleEnricher.EnrichmentResult result = enricher.enrich(items);

        assertThat(calls.get()).isZero();
        assertThat(result.extractedArticles()).isEmpty();
        assertThat(result.items()).isEqualTo(items);
    }

    @Test
    void recordsDeadLinkMetadataWithoutAddingEmptyArticleExcerpt() {
        ArticleContentPort port = url -> Optional.of(new ExtractedArticle(
                url, "", null, 404, "http"));
        ShortlistArticleEnricher enricher = new ShortlistArticleEnricher(
                port, new ArticleFetchPolicy(true, 5, 3000, 200, 10), Runnable::run);

        ShortlistArticleEnricher.EnrichmentResult result = enricher.enrich(
                List.of(item("https://example.com/dead", "keep preview")));

        assertThat(result.extractedArticles()).containsKey("https://example.com/dead");
        assertThat(result.extractedArticles().get("https://example.com/dead").httpStatus()).isEqualTo(404);
        assertThat(result.items().get(0)).doesNotContainKey("article_excerpt")
                .containsEntry("text_preview", "keep preview");
    }

    private static Map<String, Object> item(String url, String preview) {
        return Map.of(
                "source", "Hacker News",
                "title", "Title",
                "url", url,
                "engagement_score", 100,
                "text_preview", preview);
    }
}
