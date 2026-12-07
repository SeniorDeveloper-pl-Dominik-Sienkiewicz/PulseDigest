package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.content;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ExtractedArticle;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.ArticleFetchProperties;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.http.ExternalRestClients;
import pl.seniordeveloper.pulsedigest.shared.util.UrlCanonicalizer;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;

/**
 * Fetches article HTML over plain HTTP and extracts readable text and publication metadata via Jsoup.
 */
@Slf4j
final class HttpArticleContentFetcher {

    private static final int MAX_BODY_BYTES = 2 * 1024 * 1024;
    private static final String NOISE_SELECTORS = "script, style, noscript, nav, footer, header, aside";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final int maxChars;
    private final int minChars;

    HttpArticleContentFetcher(ArticleFetchProperties properties, ObjectMapper objectMapper) {
        this(ExternalRestClients.builder(Duration.ofSeconds(properties.timeoutSeconds()))
                        .defaultHeader("User-Agent", "PulseDigest/1.0 (+https://github.com/DominikSienkiewicz/PulseDigest)")
                        .defaultHeader("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
                        .build(),
                objectMapper,
                properties.maxChars(),
                properties.minChars());
    }

    HttpArticleContentFetcher(RestClient restClient, ObjectMapper objectMapper, int maxChars, int minChars) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.maxChars = maxChars;
        this.minChars = minChars;
    }

    FetchOutcome fetch(String url) {
        try {
            return restClient.get()
                    .uri(URI.create(url))
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 403 || status == 429) {
                            return new FetchOutcome(null, true, status);
                        }
                        if (!response.getStatusCode().is2xxSuccessful()) {
                            return new FetchOutcome(null, false, status);
                        }
                        MediaType contentType = response.getHeaders().getContentType();
                        if (!isHtmlOrText(contentType)) {
                            return new FetchOutcome(null, false, status);
                        }
                        String body = readBoundedBody(response.getBody());
                        return extractFromHtml(url, body, status);
                    });
        } catch (Exception e) {
            log.debug("HTTP article fetch failed for {}: {}", url, e.getMessage(), e);
            return new FetchOutcome(null, false, 0);
        }
    }

    FetchOutcome extractFromHtml(String url, String html, int httpStatus) {
        if (html == null || html.isBlank()) {
            return new FetchOutcome(null, true, httpStatus);
        }
        Document doc = Jsoup.parse(html, url);
        Instant publishedAt = extractPublishedAt(doc);

        doc.select(NOISE_SELECTORS).remove();
        Element root = selectMainContainer(doc);
        String normalized = normalizeText(root != null ? root.text() : "");
        if (normalized.length() < minChars) {
            return new FetchOutcome(null, true, httpStatus);
        }
        String truncated = normalized.length() > maxChars ? normalized.substring(0, maxChars) : normalized;
        ExtractedArticle article = new ExtractedArticle(
                UrlCanonicalizer.canonicalize(url),
                truncated,
                publishedAt,
                httpStatus,
                "http");
        return new FetchOutcome(article, false, httpStatus);
    }

    private Instant extractPublishedAt(Document doc) {
        Instant fromJsonLd = extractFromJsonLd(doc);
        if (fromJsonLd != null) {
            return fromJsonLd;
        }
        Instant fromMeta = firstParsedAttr(doc, "meta[property=article:published_time]", "content");
        if (fromMeta != null) {
            return fromMeta;
        }
        Instant fromPubdate = firstParsedAttr(doc, "meta[name=pubdate]", "content");
        if (fromPubdate != null) {
            return fromPubdate;
        }
        return firstParsedAttr(doc, "time[datetime]", "datetime");
    }

    private Instant extractFromJsonLd(Document doc) {
        for (Element script : doc.select("script[type=application/ld+json]")) {
            String json = script.data();
            if (json.isBlank()) {
                continue;
            }
            try {
                Instant parsed = findDatePublished(objectMapper.readTree(json));
                if (parsed != null) {
                    return parsed;
                }
            } catch (IOException _) {
                // Ignore malformed JSON-LD blocks on third-party pages.
            }
        }
        return null;
    }

    private static Instant findDatePublished(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isArray()) {
            for (JsonNode child : node) {
                Instant parsed = findDatePublished(child);
                if (parsed != null) {
                    return parsed;
                }
            }
            return null;
        }
        if (node.isObject()) {
            JsonNode dateNode = node.get("datePublished");
            if (dateNode != null && dateNode.isTextual()) {
                Instant parsed = PublishedDateParser.parse(dateNode.asText());
                if (parsed != null) {
                    return parsed;
                }
            }
            JsonNode graph = node.get("@graph");
            if (graph != null) {
                return findDatePublished(graph);
            }
        }
        return null;
    }

    private static Instant firstParsedAttr(Document doc, String cssQuery, String attr) {
        return doc.select(cssQuery).stream()
                .map(el -> PublishedDateParser.parse(el.attr(attr)))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    private static Element selectMainContainer(Document doc) {
        Element article = doc.selectFirst("article");
        if (article != null) {
            return article;
        }
        Element main = doc.selectFirst("main");
        return main != null ? main : doc.body();
    }

    private static String normalizeText(String text) {
        return text == null ? "" : text.replaceAll("\\s+", " ").strip();
    }

    private static boolean isHtmlOrText(MediaType contentType) {
        if (contentType == null) {
            return true;
        }
        String type = contentType.getType().toLowerCase(Locale.ROOT);
        String subtype = contentType.getSubtype().toLowerCase(Locale.ROOT);
        return "text".equals(type) || ("application".equals(type) && subtype.contains("xhtml"));
    }

    private static String readBoundedBody(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        byte[] bytes = stream.readNBytes(MAX_BODY_BYTES);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    record FetchOutcome(ExtractedArticle article, boolean fallbackEligible, int httpStatus) {
    }
}
