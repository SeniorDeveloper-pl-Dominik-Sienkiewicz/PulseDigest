package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.content;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ExtractedArticle;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.ArticleContentPort;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.ArticleFetchProperties;
import pl.seniordeveloper.pulsedigest.shared.util.UrlCanonicalizer;

import java.util.Optional;

/**
 * Outbound adapter for {@link ArticleContentPort}: tries plain HTTP + Jsoup first, falling back to
 * Firecrawl only on 403/429 or empty SPA responses when {@code report.article-fetch.firecrawl.base-url}
 * is configured.
 */
@Slf4j
@Service
public class ArticleContentAdapter implements ArticleContentPort {

    private final ArticleFetchProperties properties;
    private final HttpArticleContentFetcher httpFetcher;
    private final FirecrawlArticleContentFetcher firecrawlFetcher;

    @Autowired
    public ArticleContentAdapter(ArticleFetchProperties properties, ObjectMapper objectMapper) {
        this(properties,
                new HttpArticleContentFetcher(properties, objectMapper),
                properties.firecrawl().isConfigured()
                        ? new FirecrawlArticleContentFetcher(properties, objectMapper)
                        : null);
    }

    ArticleContentAdapter(ArticleFetchProperties properties,
                          HttpArticleContentFetcher httpFetcher,
                          FirecrawlArticleContentFetcher firecrawlFetcher) {
        this.properties = properties;
        this.httpFetcher = httpFetcher;
        this.firecrawlFetcher = firecrawlFetcher;
    }

    @Override
    public Optional<ExtractedArticle> fetch(String url) {
        if (!properties.enabled() || url == null || url.isBlank()) {
            return Optional.empty();
        }
        try {
            HttpArticleContentFetcher.FetchOutcome outcome = httpFetcher.fetch(url);
            if (outcome.article() != null) {
                return Optional.of(outcome.article());
            }
            if (outcome.httpStatus() == 404 || outcome.httpStatus() == 410) {
                return Optional.of(new ExtractedArticle(
                        UrlCanonicalizer.canonicalize(url), "", null, outcome.httpStatus(), "http"));
            }
            if (outcome.fallbackEligible() && properties.firecrawl().isConfigured() && firecrawlFetcher != null) {
                log.debug("Falling back to Firecrawl for {} (httpStatus={})", url, outcome.httpStatus());
                return firecrawlFetcher.fetch(url);
            }
            return Optional.empty();
        } catch (Exception e) {
            log.warn("Article content fetch failed for {}: {}", url, e.getMessage(), e);
            return Optional.empty();
        }
    }
}
