package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.dataset;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.JepUpdate;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.OpenJdkProperties;

import java.lang.reflect.Field;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenJdkJepAdapterIT {

    private static final String SEARCH_RESPONSE = """
            {"issues": [
              {"fields": {"summary": "JEP 456: Virtual Threads", "customfield_10701": "456"},
               "changelog": {"histories": [
                 {"created": "%s",
                  "items": [{"field": "status", "fromString": "Targeted", "toString": "Integrated"}]}]}}
            ]}
            """.formatted(ZonedDateTime.now(ZoneOffset.UTC).minusHours(6)
                    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ")));

    private WireMockServer wireMock;
    private OpenJdkJepAdapter adapter;

    @BeforeEach
    void setUp() throws Exception {
        wireMock = new WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort());
        wireMock.start();

        OpenJdkProperties props =
                new OpenJdkProperties(
                        "http://localhost:" + wireMock.port(),
                        7,
                        List.of("Integrated"));
        adapter = new OpenJdkJepAdapter(props, new ObjectMapper());

        RestClient testClient = RestClient.builder()
                .baseUrl("http://localhost:" + wireMock.port())
                .defaultHeader("Accept", "application/json")
                .build();

        Field restClientField = OpenJdkJepAdapter.class.getDeclaredField("restClient");
        restClientField.setAccessible(true);
        restClientField.set(adapter, testClient);
    }

    @AfterEach
    void tearDown() {
        if (wireMock != null) {
            wireMock.stop();
        }
    }

    @Test
    void fetchesAndParsesJepUpdates() {
        wireMock.stubFor(get(urlPathEqualTo("/rest/api/2/search"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(SEARCH_RESPONSE)));

        List<JepUpdate> updates = adapter.fetchJepUpdates();

        assertThat(updates).hasSize(1);
        assertThat(updates.get(0).jepId()).isEqualTo("JEP-456");
        assertThat(wireMock.findAll(getRequestedFor(urlPathEqualTo("/rest/api/2/search")))).hasSize(1);
    }

    @Test
    void propagatesHttpErrorOnApiReturns503() {
        wireMock.stubFor(get(urlPathEqualTo("/rest/api/2/search"))
                .willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> adapter.fetchJepUpdates())
                .isInstanceOf(RuntimeException.class);
    }
}
