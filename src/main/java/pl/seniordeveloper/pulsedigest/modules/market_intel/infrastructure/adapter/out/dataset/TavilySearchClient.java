package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.dataset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.WebSearchHit;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.WebSearchProperties;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.http.ExternalRestClients;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Hand-rolled REST client for Tavily {@code POST /search}.
 */
final class TavilySearchClient {

    private static final String PROVIDER = "tavily";

    private final WebSearchProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    TavilySearchClient(WebSearchProperties properties, ObjectMapper objectMapper) {
        this(properties, objectMapper, buildClient(properties));
    }

    TavilySearchClient(WebSearchProperties properties, ObjectMapper objectMapper, RestClient restClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = restClient;
    }

    private static RestClient buildClient(WebSearchProperties properties) {
        return ExternalRestClients.builder()
                .baseUrl(properties.tavily().baseUrl())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    List<WebSearchHit> searchAll() {
        List<WebSearchHit> hits = new ArrayList<>();
        for (WebSearchProperties.QuerySpec spec : properties.queries()) {
            hits.addAll(searchOne(spec));
        }
        return hits;
    }

    private List<WebSearchHit> searchOne(WebSearchProperties.QuerySpec spec) {
        Map<String, Object> body = Map.of(
                "api_key", properties.tavily().apiKey(),
                "query", spec.query(),
                "days", properties.lookbackDays(),
                "max_results", properties.maxResultsPerQuery(),
                "include_answer", false
        );
        String json = restClient.post()
                .uri("/search")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.tavily().apiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(String.class);
        if (json == null || json.isBlank()) {
            return List.of();
        }
        return parseResponse(json, spec);
    }

    private List<WebSearchHit> parseResponse(String json, WebSearchProperties.QuerySpec spec) {
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode results = root.path("results");
            List<WebSearchHit> hits = new ArrayList<>();
            for (JsonNode item : results) {
                String url = item.path("url").asText("").strip();
                String title = item.path("title").asText("").strip();
                if (url.isBlank() || title.isBlank()) {
                    continue;
                }
                String snippet = item.path("content").asText("").strip();
                Instant publishedAt = WebSearchDateParser.parse(item.path("published_date").asText(""));
                hits.add(new WebSearchHit(title, url, spec.label(), spec.pool(), snippet, publishedAt, PROVIDER));
            }
            return hits;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to parse Tavily search response for " + spec.label(), e);
        }
    }
}
