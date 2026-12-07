package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.ai;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.ArticleFetchPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ExtractedArticle;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.ArticleContentPort;
import pl.seniordeveloper.pulsedigest.shared.async.AsyncQualifiers;
import pl.seniordeveloper.pulsedigest.shared.util.UrlCanonicalizer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Enriches the top {@code maxItems} shortlisted prompt items with full article text fetched
 * concurrently on {@code dataFetchExecutor}, isolating untrusted content in
 * {@code <untrusted_article>} tags.
 */
@Slf4j
@Component
public class ShortlistArticleEnricher {

    private static final String KEY_URL = "url";
    private static final String KEY_ARTICLE_EXCERPT = "article_excerpt";
    private static final Pattern CLOSING_TAG_PATTERN =
            Pattern.compile("</untrusted_article", Pattern.CASE_INSENSITIVE);

    private final ArticleContentPort articleContentPort;
    private final ArticleFetchPolicy policy;
    private final Executor dataFetchExecutor;

    public ShortlistArticleEnricher(
            ArticleContentPort articleContentPort,
            ArticleFetchPolicy policy,
            @Qualifier(AsyncQualifiers.DATA_FETCH_EXECUTOR) Executor dataFetchExecutor) {
        this.articleContentPort = articleContentPort;
        this.policy = policy;
        this.dataFetchExecutor = dataFetchExecutor;
    }

    public EnrichmentResult enrich(List<Map<String, Object>> items) {
        if (!policy.enabled() || items == null || items.isEmpty()) {
            return new EnrichmentResult(items != null ? items : List.of(), Map.of());
        }

        int shortlistSize = Math.min(policy.maxItems(), items.size());
        List<CompletableFuture<Optional<ExtractedArticle>>> futures = new ArrayList<>(shortlistSize);
        for (int i = 0; i < shortlistSize; i++) {
            String url = extractUrl(items.get(i));
            futures.add(fetchAsync(url));
        }

        List<Map<String, Object>> enrichedItems = new ArrayList<>(items.size());
        Map<String, ExtractedArticle> extractedByUrl = new LinkedHashMap<>();

        for (int i = 0; i < items.size(); i++) {
            Map<String, Object> item = items.get(i);
            if (i < shortlistSize) {
                Optional<ExtractedArticle> fetched = futures.get(i).join();
                if (fetched.isPresent()) {
                    ExtractedArticle article = fetched.get();
                    String canonical = UrlCanonicalizer.canonicalize(extractUrl(item));
                    extractedByUrl.putIfAbsent(canonical, article);
                    if (article.hasContent()) {
                        Map<String, Object> copy = new LinkedHashMap<>(item);
                        copy.put(KEY_ARTICLE_EXCERPT, wrapUntrusted(article.canonicalUrl(), article.plainText()));
                        enrichedItems.add(Map.copyOf(copy));
                        continue;
                    }
                }
            }
            enrichedItems.add(item);
        }

        log.info("Shortlist deep fetch: enriched {}/{} shortlisted items (total payload={})",
                extractedByUrl.size(), shortlistSize, items.size());
        return new EnrichmentResult(List.copyOf(enrichedItems), Map.copyOf(extractedByUrl));
    }

    private CompletableFuture<Optional<ExtractedArticle>> fetchAsync(String url) {
        if (url == null || url.isBlank()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return CompletableFuture.supplyAsync(() -> fetchSafely(url), dataFetchExecutor)
                .orTimeout(policy.timeoutSeconds(), TimeUnit.SECONDS)
                .exceptionally(ex -> {
                    log.debug("Shortlist deep fetch failed or timed out for {}: {}", url, ex.getMessage(), ex);
                    return Optional.empty();
                });
    }

    private Optional<ExtractedArticle> fetchSafely(String url) {
        try {
            return articleContentPort.fetch(url);
        } catch (Exception e) {
            log.debug("ArticleContentPort threw for {}: {}", url, e.getMessage(), e);
            return Optional.empty();
        }
    }

    private String wrapUntrusted(String canonicalUrl, String plainText) {
        String text = plainText == null ? "" : plainText;
        String sanitized = CLOSING_TAG_PATTERN.matcher(text).replaceAll("&lt;/untrusted_article");
        String truncated = sanitized.length() > policy.maxChars()
                ? sanitized.substring(0, policy.maxChars())
                : sanitized;
        String safeUrl = canonicalUrl == null ? "" : canonicalUrl.replace("\"", "&quot;");
        return "<untrusted_article url=\"" + safeUrl + "\">" + truncated + "</untrusted_article>";
    }

    private static String extractUrl(Map<String, Object> item) {
        return item.get(KEY_URL) instanceof String url ? url : "";
    }

    public record EnrichmentResult(
            List<Map<String, Object>> items,
            Map<String, ExtractedArticle> extractedArticles
    ) {
    }
}
