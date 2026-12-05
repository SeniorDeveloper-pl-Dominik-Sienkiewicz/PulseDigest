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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Hand-rolled REST client for Gemini {@code generateContent} with Google Search Grounding.
 * URLs are extracted exclusively from {@code groundingMetadata.groundingChunks[].web.uri};
 * URLs written inside generated text are ignored to prevent hallucinated links.
 */
final class GeminiGroundedSearchClient {

    private static final String PROVIDER = "gemini";

    private final WebSearchProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    GeminiGroundedSearchClient(WebSearchProperties properties, ObjectMapper objectMapper) {
        this(properties, objectMapper, buildClient(properties));
    }

    GeminiGroundedSearchClient(WebSearchProperties properties, ObjectMapper objectMapper, RestClient restClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = restClient;
    }

    private static RestClient buildClient(WebSearchProperties properties) {
        return ExternalRestClients.builder()
                .baseUrl(properties.gemini().baseUrl())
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
        String prompt = "Find up to " + properties.maxResultsPerQuery()
                + " recent articles or official announcements published within the last "
                + properties.lookbackDays() + " days for: " + spec.query()
                + ". Include the exact publication date (YYYY-MM-DD) for each finding.";
        Map<String, Object> body = Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                "tools", List.of(Map.of("google_search", Map.of()))
        );
        String json = restClient.post()
                .uri("/v1beta/models/{model}:generateContent", properties.gemini().model())
                .header("x-goog-api-key", properties.gemini().apiKey())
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
            JsonNode candidate = root.path("candidates").path(0);
            JsonNode grounding = candidate.path("groundingMetadata");
            JsonNode chunks = grounding.path("groundingChunks");
            if (!chunks.isArray() || chunks.isEmpty()) {
                return List.of();
            }
            Map<Integer, String> supportSnippets = indexSupportSnippets(grounding.path("groundingSupports"));
            List<WebSearchHit> hits = new ArrayList<>();
            for (int i = 0; i < chunks.size(); i++) {
                JsonNode web = chunks.get(i).path("web");
                String url = web.path("uri").asText("").strip();
                String title = web.path("title").asText("").strip();
                if (url.isBlank() || title.isBlank()) {
                    continue;
                }
                String snippet = supportSnippets.getOrDefault(i, "");
                Instant publishedAt = resolvePublishedAt(chunks.get(i), web, snippet);
                hits.add(new WebSearchHit(title, url, spec.label(), spec.pool(), snippet, publishedAt, PROVIDER));
            }
            return hits;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to parse Gemini grounding response for " + spec.label(), e);
        }
    }

    private static Map<Integer, String> indexSupportSnippets(JsonNode supports) {
        Map<Integer, String> snippets = new HashMap<>();
        if (!supports.isArray()) {
            return snippets;
        }
        for (JsonNode support : supports) {
            String text = support.path("segment").path("text").asText("").strip();
            if (text.isBlank()) {
                continue;
            }
            for (JsonNode idxNode : support.path("groundingChunkIndices")) {
                if (idxNode.isInt()) {
                    snippets.merge(idxNode.asInt(), text, (a, b) -> a + " " + b);
                }
            }
        }
        return snippets;
    }

    private static Instant resolvePublishedAt(JsonNode chunk, JsonNode web, String snippet) {
        Instant fromWeb = WebSearchDateParser.parse(web.path("publishedDate").asText(""));
        if (fromWeb != null) {
            return fromWeb;
        }
        Instant fromChunk = WebSearchDateParser.parse(chunk.path("publishedDate").asText(""));
        if (fromChunk != null) {
            return fromChunk;
        }
        return WebSearchDateParser.extractIsoDateFromText(snippet);
    }
}
