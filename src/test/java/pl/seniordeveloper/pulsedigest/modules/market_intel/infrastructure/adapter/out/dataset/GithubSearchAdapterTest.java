package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.dataset;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.GithubRepo;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.GithubApiProperties;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.GithubProperties;

import org.mockito.ArgumentCaptor;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GithubSearchAdapterTest {

    @Test
    void fetchTrendingReposMapsApiResponseAndFallbackFields() throws Exception {
        GithubSearchAdapter adapter = adapter("language:java", 3, """
                {
                  "items": [
                    {
                      "full_name": "spring/project",
                      "description": "Framework",
                      "stargazers_count": 100,
                      "html_url": "https://github.com/spring/project"
                    },
                    {
                      "full_name": null,
                      "description": null,
                      "stargazers_count": null,
                      "html_url": null
                    }
                  ]
                }
                """);

        List<GithubRepo> repos = adapter.fetchTrendingRepos();

        assertThat(repos).hasSize(2);
        assertThat(repos.getFirst().name()).isEqualTo("spring/project");
        assertThat(repos.getFirst().stars()).isEqualTo(100);
        assertThat(repos.get(1).name()).isEqualTo("Brak nazwy");
        assertThat(repos.get(1).description()).isEmpty();
        assertThat(repos.get(1).url()).isEmpty();
    }

    @Test
    void fetchTrendingReposReturnsEmptyForBlankQueryEmptyItemsAndErrors() throws Exception {
        assertThat(adapter("", 3, "{\"items\":[]}").fetchTrendingRepos()).isEmpty();
        assertThat(adapter("language:java", 3, "{\"items\":[]}").fetchTrendingRepos()).isEmpty();
        assertThat(adapter("language:java", 3, "NOT JSON").fetchTrendingRepos()).isEmpty();
    }

    @Test
    void fetchTrendingReposUsesConfiguredLookbackWindow() throws Exception {
        URI uri = searchUri(new GithubProperties("language:java", 3, 4));

        // The date must use the configured 4-day window, not the old hardcoded 1 day.
        // UTC, like the adapter: with the default zone this assertion is a day out — and therefore
        // red — for every run between local midnight and UTC midnight.
        String expectedDate = LocalDate.now(ZoneOffset.UTC).minusDays(4).toString();
        assertThat(uri.toString()).contains(expectedDate);
    }

    /**
     * Given a 4-day window, when the adapter searches, then only repositories created inside it
     * compete. With {@code pushed:>=} and sort-by-stars every edition got the same long-established
     * repositories, because any large repository is pushed to every day.
     */
    @Test
    void fetchTrendingReposAsksOnlyForRepositoriesCreatedInsideTheWindow() throws Exception {
        URI uri = searchUri(new GithubProperties("topic:llm stars:>=100", 3, 4));

        String expectedDate = LocalDate.now(ZoneOffset.UTC).minusDays(4).toString();
        assertThat(uri.getQuery())
                .contains("q=topic:llm stars:>=100 created:>=" + expectedDate)
                .doesNotContain("pushed:");
    }

    /**
     * GitHub applies AND/OR/NOT to free-text terms only. {@code (topic:ai OR topic:llm)} returns
     * zero results with HTTP 200, and without the parentheses the API answers 422, so a query of
     * that shape silences the source in every edition while no failure path reports it.
     */
    @Test
    void configuredQueryAppliesNoLogicalOperatorToQualifiers() {
        assertThat(configuredQuery())
                .doesNotContainPattern("[\\w-]+:\\S+\\s+(OR|AND|NOT)\\s+\\(?[\\w-]+:");
    }

    @SuppressWarnings("unchecked")
    private static String configuredQuery() {
        try (InputStream yaml = GithubSearchAdapterTest.class.getResourceAsStream("/application.yaml")) {
            Map<String, Object> root = new Yaml().load(yaml);
            Map<String, Object> report = (Map<String, Object>) root.get("report");
            Map<String, Object> github = (Map<String, Object>) report.get("github");
            return (String) github.get("query");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static URI searchUri(GithubProperties props) throws Exception {
        GithubSearchAdapter adapter = new GithubSearchAdapter(new ObjectMapper(), props, new GithubApiProperties(""));
        Field propsField = GithubSearchAdapter.class.getDeclaredField("props");
        propsField.setAccessible(true);
        propsField.set(adapter, props);

        ArgumentCaptor<URI> uriCaptor = ArgumentCaptor.forClass(URI.class);
        RestClient restClient = mock(RestClient.class);
        RestClient.RequestHeadersUriSpec uriSpec = mock(RestClient.RequestHeadersUriSpec.class);
        RestClient.ResponseSpec responseSpec = mock(RestClient.ResponseSpec.class);
        when(restClient.get()).thenReturn(uriSpec);
        when(uriSpec.uri(uriCaptor.capture())).thenReturn(uriSpec);
        when(uriSpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.body(String.class)).thenReturn("{\"items\":[]}");
        Field restClientField = GithubSearchAdapter.class.getDeclaredField("restClient");
        restClientField.setAccessible(true);
        restClientField.set(adapter, restClient);

        adapter.fetchTrendingRepos();
        return uriCaptor.getValue();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static GithubSearchAdapter adapter(String query, int limit, String responseBody) throws Exception {
        GithubProperties props = new GithubProperties(query, limit, 1);
        GithubSearchAdapter adapter = new GithubSearchAdapter(new ObjectMapper(), props, new GithubApiProperties(""));

        Field propsField = GithubSearchAdapter.class.getDeclaredField("props");
        propsField.setAccessible(true);
        propsField.set(adapter, props);

        RestClient restClient = mock(RestClient.class);
        RestClient.RequestHeadersUriSpec uriSpec = mock(RestClient.RequestHeadersUriSpec.class);
        RestClient.ResponseSpec responseSpec = mock(RestClient.ResponseSpec.class);
        when(restClient.get()).thenReturn(uriSpec);
        when(uriSpec.uri(any(URI.class))).thenReturn(uriSpec);
        when(uriSpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.body(String.class)).thenReturn(responseBody);

        Field restClientField = GithubSearchAdapter.class.getDeclaredField("restClient");
        restClientField.setAccessible(true);
        restClientField.set(adapter, restClient);
        return adapter;
    }
}
