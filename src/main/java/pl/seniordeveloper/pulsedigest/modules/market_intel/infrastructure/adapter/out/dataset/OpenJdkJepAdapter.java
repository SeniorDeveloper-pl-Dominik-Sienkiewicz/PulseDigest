package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.dataset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.JepUpdate;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.OpenJdkProperties;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.http.ExternalRestClients;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Detects JEP status changes from the JDK Bug System (JBS), where JEP status actually lives.
 *
 * <p>Commit messages on {@code openjdk/jdk} name a JEP ("Implement JEP 547: …") but never its
 * status, so the commit-based predecessor of this adapter reported nothing in any edition.
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class OpenJdkJepAdapter {

    private static final String SEARCH_PATH = "/rest/api/2/search";
    /** The JBS custom field holding the JEP number; drafts that have no number yet leave it null. */
    private static final String JEP_NUMBER_FIELD = "customfield_10701";
    private static final int MAX_RESULTS = 100;
    private static final DateTimeFormatter JIRA_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ");
    private static final Pattern SUMMARY_PREFIX = Pattern.compile("^JEP\\s+(\\d+)\\s*:\\s*");

    private final OpenJdkProperties properties;
    private final ObjectMapper objectMapper;
    private RestClient restClient;

    @PostConstruct
    void init() {
        this.restClient = ExternalRestClients.builder()
                .baseUrl(properties.baseUrl())
                .defaultHeader("Accept", "application/json")
                .defaultHeader("User-Agent", "PulseDigest/1.0")
                .build();
    }

    public List<JepUpdate> fetchJepUpdates() {
        // HTTP errors propagate so MarketResearchService.fetchSource marks the source FAILED.
        String jql = "issuetype = JEP AND updated >= -" + properties.lookbackDays() + "d ORDER BY updated DESC";
        String json = restClient.get()
                .uri(uri -> uri.path(SEARCH_PATH)
                        .queryParam("jql", "{jql}")
                        .queryParam("fields", "summary," + JEP_NUMBER_FIELD)
                        .queryParam("expand", "changelog")
                        .queryParam("maxResults", MAX_RESULTS)
                        .build(jql))
                .retrieve()
                .body(String.class);
        if (json == null || json.isBlank()) {
            return List.of();
        }
        ZonedDateTime cutoff = ZonedDateTime.now(ZoneOffset.UTC).minusDays(properties.lookbackDays());
        List<JepUpdate> updates = parseJepUpdates(json, cutoff);
        log.info("OpenJDK JEP: {} updates (lookback={}d)", updates.size(), properties.lookbackDays());
        return updates;
    }

    private List<JepUpdate> parseJepUpdates(String json, ZonedDateTime cutoff) {
        Set<String> relevantStatuses = properties.relevantStatuses().stream()
                .map(s -> s.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        try {
            List<JepUpdate> result = new ArrayList<>();
            for (JsonNode issue : objectMapper.readTree(json).path("issues")) {
                parseIssue(issue, cutoff, relevantStatuses).ifPresent(result::add);
            }
            return result;
        } catch (Exception e) {
            log.warn("OpenJDK JEP parse failed: {}", e.getMessage(), e);
            return List.of();
        }
    }

    private Optional<JepUpdate> parseIssue(JsonNode issue, ZonedDateTime cutoff, Set<String> relevantStatuses) {
        String summary = issue.path("fields").path("summary").asText("");
        Optional<String> number = jepNumber(issue.path("fields").path(JEP_NUMBER_FIELD), summary);
        if (number.isEmpty()) {
            return Optional.empty();
        }
        return latestStatusChange(issue.path("changelog").path("histories"), cutoff)
                .filter(change -> relevantStatuses.contains(change.status().toLowerCase(Locale.ROOT)))
                .map(change -> new JepUpdate(
                        "JEP-" + number.get(),
                        SUMMARY_PREFIX.matcher(summary).replaceFirst(""),
                        change.status(),
                        change.at().toLocalDateTime(),
                        "https://openjdk.org/jeps/" + number.get()));
    }

    private static Optional<String> jepNumber(JsonNode field, String summary) {
        if (field.isValueNode() && !field.isNull() && !field.asText().isBlank()) {
            return Optional.of(field.asText().trim());
        }
        Matcher fromSummary = SUMMARY_PREFIX.matcher(summary);
        return fromSummary.find() ? Optional.of(fromSummary.group(1)) : Optional.empty();
    }

    /**
     * The most recent status the JEP reached inside the window. A closing that sets a resolution
     * reports the resolution, because in JBS "Delivered" and "Withdrawn" are resolutions of Closed.
     */
    private static Optional<StatusChange> latestStatusChange(JsonNode histories, ZonedDateTime cutoff) {
        StatusChange latest = null;
        for (JsonNode history : histories) {
            Optional<ZonedDateTime> at = parseTime(history.path("created").asText(""));
            if (at.isEmpty() || at.get().isBefore(cutoff)) {
                continue;
            }
            String status = null;
            String resolution = null;
            for (JsonNode item : history.path("items")) {
                String field = item.path("field").asText("");
                String to = item.path("toString").isTextual() ? item.path("toString").asText() : null;
                if ("status".equals(field)) {
                    status = to;
                } else if ("resolution".equals(field)) {
                    resolution = to;
                }
            }
            String reached = resolution != null ? resolution : status;
            if (reached != null && (latest == null || at.get().isAfter(latest.at()))) {
                latest = new StatusChange(reached, at.get());
            }
        }
        return Optional.ofNullable(latest);
    }

    private static Optional<ZonedDateTime> parseTime(String raw) {
        try {
            return Optional.of(ZonedDateTime.parse(raw, JIRA_TIME).withZoneSameInstant(ZoneOffset.UTC));
        } catch (DateTimeParseException _) {
            return Optional.empty();
        }
    }

    private record StatusChange(String status, ZonedDateTime at) {
    }
}
