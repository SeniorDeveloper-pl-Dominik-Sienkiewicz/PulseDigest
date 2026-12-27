package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ExtractedArticle;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.ArticleFetchProperties;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.http.ExternalRestClients;
import pl.seniordeveloper.pulsedigest.shared.util.UrlCanonicalizer;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Fallback article content fetcher calling Firecrawl's {@code POST /v1/scrape} endpoint when plain
 * HTTP returns 403/429 or an empty SPA shell.
 */
@Slf4j
final class FirecrawlArticleContentFetcher {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final int maxChars;
    private final int minChars;

    FirecrawlArticleContentFetcher(ArticleFetchProperties properties, ObjectMapper objectMapper) {
        this(buildClient(properties), objectMapper, properties.maxChars(), properties.minChars());
    }

    FirecrawlArticleContentFetcher(RestClient restClient, ObjectMapper objectMapper, int maxChars, int minChars) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.maxChars = maxChars;
        this.minChars = minChars;
    }

    private static RestClient buildClient(ArticleFetchProperties properties) {
        RestClient.Builder builder = ExternalRestClients.builder(Duration.ofSeconds(properties.timeoutSeconds()))
                .baseUrl(properties.firecrawl().baseUrl())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
        if (!properties.firecrawl().apiKey().isBlank()) {
            builder.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + properties.firecrawl().apiKey());
        }
        return builder.build();
    }

    Optional<ExtractedArticle> fetch(String url) {
        try {
            String requestBody = objectMapper.writeValueAsString(Map.of(
                    "url", url,
                    "formats", List.of("markdown"),
                    "onlyMainContent", true));
            String raw = restClient.post()
                    .uri("/v1/scrape")
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);
            if (raw == null || raw.isBlank()) {
                return Optional.empty();
            }
            FirecrawlResponse response = objectMapper.readValue(raw, FirecrawlResponse.class);
            if (!Boolean.TRUE.equals(response.success()) || response.data() == null) {
                return Optional.empty();
            }
            String normalized = normalizeMarkdown(response.data().markdown());
            if (normalized.length() < minChars) {
                return Optional.empty();
            }
            String truncated = normalized.length() > maxChars ? normalized.substring(0, maxChars) : normalized;
            Instant publishedAt = response.data().metadata() != null
                    ? PublishedDateParser.parse(response.data().metadata().publishedTime())
                    : null;
            int statusCode = response.data().metadata() != null && response.data().metadata().statusCode() != null
                    ? response.data().metadata().statusCode()
                    : 200;
            return Optional.of(new ExtractedArticle(
                    UrlCanonicalizer.canonicalize(url),
                    truncated,
                    publishedAt,
                    statusCode,
                    "firecrawl"));
        } catch (Exception e) {
            log.debug("Firecrawl scrape failed for {}: {}", url, e.getMessage(), e);
            return Optional.empty();
        }
    }

    private static String normalizeMarkdown(String markdown) {
        return markdown == null ? "" : markdown.replaceAll("\\s+", " ").strip();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record FirecrawlResponse(Boolean success, FirecrawlData data) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record FirecrawlData(String markdown, FirecrawlMetadata metadata) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record FirecrawlMetadata(String publishedTime, Integer statusCode) {
    }
}
