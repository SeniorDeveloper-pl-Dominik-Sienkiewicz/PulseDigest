package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.dataset;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.http.ExternalRestClients;
import org.springframework.web.util.UriComponentsBuilder;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.GithubRepo;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.GithubApiProperties;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.GithubProperties;

import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Finds the most interesting repositories on GitHub, as evidence of adoption: code over talk.
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class GithubSearchAdapter {

    private static final String API_URL = "https://api.github.com/search/repositories";

    private final ObjectMapper objectMapper;
    private final GithubProperties props;
    private final GithubApiProperties githubApi;
    private RestClient restClient;

    @PostConstruct
    void init() {
        this.restClient = ExternalRestClients.builder()
                .defaultHeader(HttpHeaders.ACCEPT, "application/vnd.github.v3+json")
                .defaultHeader(HttpHeaders.USER_AGENT, "IT-Market-Report-App")
                .defaultHeaders(githubApi::authorize)
                .build();
    }

    public List<GithubRepo> fetchTrendingRepos() {
        if (props == null || props.query() == null || props.query().isBlank()) {
            log.warn("Brak konfiguracji github.query w application.yaml. Pomijam GitHuba.");
            return List.of();
        }

        int lookbackDays = props.lookbackDays() > 0 ? props.lookbackDays() : 1;
        String createdSince = LocalDate.now(ZoneOffset.UTC).minusDays(lookbackDays).toString();
        // `pushed:>=` admits every established repository, since all of them are pushed to daily;
        // sorted by stars, that returned the same handful in every edition.
        String query = props.query() + " created:>=" + createdSince;
        log.info("Przeszukuję GitHub: {}", query);
        int limit = props.limit() > 0 ? props.limit() : 5;

        // HTTP/transport errors propagate so MarketResearchService.fetchSource marks the source FAILED.
        URI uri = UriComponentsBuilder.fromUriString(API_URL)
                .queryParam("q", query)
                .queryParam("sort", "stars")
                .queryParam("order", "desc")
                .queryParam("per_page", limit)
                .build()
                .toUri();

        String rawJson = restClient.get()
                .uri(uri)
                .retrieve()
                .body(String.class);

        GhResponse response;
        try {
            response = objectMapper.readValue(rawJson, GhResponse.class);
        } catch (Exception e) {
            log.warn("GitHub Search response parse failed: {}", e.getMessage(), e);
            return List.of();
        }

        if (response.items() == null || response.items().isEmpty()) {
            log.info("Nie znaleziono pasujących repozytoriów dla GH Search.");
            return List.of();
        }

        List<GithubRepo> repos = response.items().stream()
                .limit(limit)
                .map(it -> new GithubRepo(
                        it.fullName() != null ? it.fullName() : "Brak nazwy",
                        it.description() != null ? it.description() : "",
                        it.stargazersCount() != null ? it.stargazersCount() : 0,
                        it.htmlUrl() != null ? it.htmlUrl() : ""
                ))
                .toList();

        log.info("Znaleziono {} repozytoriów na platformie GitHub.", repos.size());
        return repos;
    }

    // -------------------------------------------------------------------------
    // Struktura API GitHub
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record GhResponse(List<GhItem> items) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record GhItem(
            @JsonProperty("full_name") String fullName,
            String description,
            @JsonProperty("stargazers_count") Integer stargazersCount,
            @JsonProperty("html_url") String htmlUrl
    ) {
    }
}
