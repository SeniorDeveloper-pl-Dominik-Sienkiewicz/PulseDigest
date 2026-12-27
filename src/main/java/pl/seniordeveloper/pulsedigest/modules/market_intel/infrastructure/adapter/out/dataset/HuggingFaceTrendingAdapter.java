package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.dataset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.http.ExternalRestClients;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.HuggingFaceModel;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.HuggingFaceProperties;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Optional;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Fetches trending AI models from the public Hugging Face Hub API.
 */
@Slf4j
@Service
public class HuggingFaceTrendingAdapter {

    private final HuggingFaceProperties properties;
    private final ObjectMapper objectMapper;
    private RestClient restClient;

    @Autowired
    public HuggingFaceTrendingAdapter(HuggingFaceProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    void init() {
        this.restClient = ExternalRestClients.builder()
                .baseUrl(properties.baseUrl())
                .defaultHeader("Accept", "application/json")
                .defaultHeader("User-Agent", "PulseDigest/1.0")
                .build();
    }

    public List<HuggingFaceModel> fetchTrendingModels() {
        // HTTP errors propagate so MarketResearchService.fetchSource marks the source FAILED.
        String json = restClient.get()
                .uri(uri -> uri
                        .queryParam("sort", "trendingScore")
                        .queryParam("direction", "-1")
                        .queryParam("limit", properties.limit())
                        .build())
                .retrieve()
                .body(String.class);
        if (json == null || json.isBlank()) {
            return List.of();
        }
        List<HuggingFaceModel> models = parseModels(json);
        log.info("Hugging Face: {} trending models (limit={})", models.size(), properties.limit());
        return models;
    }

    List<HuggingFaceModel> parseModels(String json) {
        Set<String> relevantPipelines = new HashSet<>(properties.relevantPipelines());
        try {
            JsonNode arr = objectMapper.readTree(json);
            List<HuggingFaceModel> result = new ArrayList<>();
            for (JsonNode node : arr) {
                parseNode(node, relevantPipelines).ifPresent(result::add);
            }
            return result;
        } catch (Exception e) {
            log.warn("Hugging Face parse failed: {}", e.getMessage(), e);
            return List.of();
        }
    }

    private Optional<HuggingFaceModel> parseNode(JsonNode node, Set<String> relevantPipelines) {
        String id = node.path("modelId").asText(node.path("id").asText(""));
        if (id.isBlank() || isReupload(id)) {
            return Optional.empty();
        }
        String pipelineTag = node.path("pipeline_tag").asText("");
        if (!relevantPipelines.isEmpty() && !relevantPipelines.contains(pipelineTag)) {
            return Optional.empty();
        }
        long downloads = node.path("downloads").asLong(0);
        long likes = node.path("likes").asLong(0);
        if (likes < properties.minLikes() && downloads < properties.minDownloads()) {
            return Optional.empty();
        }
        LocalDateTime lastModified = parseTimestamp(node.path("lastModified").asText(""));
        String author = id.contains("/") ? id.substring(0, id.indexOf('/')) : "";
        String url = "https://huggingface.co/" + id;
        return Optional.of(new HuggingFaceModel(id, author, downloads, likes, lastModified, pipelineTag, url));
    }

    private boolean isReupload(String modelId) {
        String name = modelId.toLowerCase(Locale.ROOT);
        return properties.excludedNameMarkers().stream()
                .anyMatch(marker -> name.contains(marker.toLowerCase(Locale.ROOT)));
    }

    private LocalDateTime parseTimestamp(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(raw, DateTimeFormatter.ISO_DATE_TIME);
        } catch (Exception _) {
            return null;
        }
    }
}
