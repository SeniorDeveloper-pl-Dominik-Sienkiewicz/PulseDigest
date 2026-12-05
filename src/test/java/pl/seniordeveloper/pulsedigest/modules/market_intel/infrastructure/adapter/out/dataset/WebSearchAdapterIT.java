package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.dataset;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.WebSearchHit;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.WebSearchProperties;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebSearchAdapterIT {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-05T12:00:00Z"), ZoneOffset.UTC);

    private WireMockServer wireMock;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        wireMock = new WireMockServer(wireMockConfig().dynamicPort());
        wireMock.start();
    }

    @AfterEach
    void tearDown() {
        wireMock.stop();
    }

    private WebSearchAdapter adapter(String tavilyKey, String geminiKey) {
        WebSearchProperties props = new WebSearchProperties(
                true,
                7,
                5,
                new WebSearchProperties.Tavily(wireMock.baseUrl(), tavilyKey),
                new WebSearchProperties.Gemini(wireMock.baseUrl(), geminiKey, "gemini-2.5-flash"),
                List.of(new WebSearchProperties.QuerySpec("PL/EU Regulation", "REGULATORY", "DORA AI Act Poland"))
        );
        RestClient client = RestClient.builder()
                .requestFactory(new JdkClientHttpRequestFactory(
                        HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()))
                .baseUrl(wireMock.baseUrl())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
        return new WebSearchAdapter(
                props,
                new TavilySearchClient(props, objectMapper, client),
                new GeminiGroundedSearchClient(props, objectMapper, client),
                Runnable::run,
                FIXED_CLOCK);
    }

    @Test
    void mergesTavilyAndGeminiHitsCanonicalizesAndDeduplicatesByUrl() {
        wireMock.stubFor(post(urlEqualTo("/search"))
                .withHeader("Authorization", equalTo("Bearer tavily-secret"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "results": [
                                    {
                                      "title": "DORA Enforcement Update",
                                      "url": "https://prawo.pl/dora-update?utm_source=tavily",
                                      "content": "Polish KNF guidance on DORA.",
                                      "published_date": "2026-12-03T10:00:00Z"
                                    },
                                    {
                                      "title": "NIS2 Poland Timeline",
                                      "url": "https://uodo.gov.pl/nis2",
                                      "content": "New NIS2 obligations.",
                                      "published_date": "2026-12-01"
                                    }
                                  ]
                                }
                                """)));

        wireMock.stubFor(post(urlEqualTo("/v1beta/models/gemini-2.5-flash:generateContent"))
                .withHeader("x-goog-api-key", equalTo("gemini-secret"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "candidates": [
                                    {
                                      "content": {
                                        "parts": [
                                          { "text": "See https://hallucinated.invalid/fake for details." }
                                        ]
                                      },
                                      "groundingMetadata": {
                                        "groundingChunks": [
                                          {
                                            "web": {
                                              "uri": "https://prawo.pl/dora-update?fbclid=123",
                                              "title": "DORA Enforcement Update (Gemini)"
                                            }
                                          },
                                          {
                                            "web": {
                                              "uri": "https://cert.pl/ai-act-alert",
                                              "title": "CERT Polska AI Act Alert"
                                            }
                                          }
                                        ],
                                        "groundingSupports": [
                                          {
                                            "segment": { "text": "Published 2026-12-04: CERT Polska issued guidance." },
                                            "groundingChunkIndices": [1]
                                          }
                                        ]
                                      }
                                    }
                                  ]
                                }
                                """)));

        List<WebSearchHit> hits = adapter("tavily-secret", "gemini-secret").fetchWebSearchHits();

        assertThat(hits).hasSize(3);
        assertThat(hits).extracting(WebSearchHit::url)
                .containsExactly(
                        "https://prawo.pl/dora-update",
                        "https://uodo.gov.pl/nis2",
                        "https://cert.pl/ai-act-alert"
                )
                .doesNotContain("https://hallucinated.invalid/fake");
    }

    @Test
    void dropsHitsOlderThanLookbackDaysOrMissingPublishedDate() {
        wireMock.stubFor(post(urlEqualTo("/search"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "results": [
                                    {
                                      "title": "Fresh Hit",
                                      "url": "https://example.com/fresh",
                                      "content": "Recent.",
                                      "published_date": "2026-12-02"
                                    },
                                    {
                                      "title": "Stale Hit",
                                      "url": "https://example.com/stale",
                                      "content": "Too old.",
                                      "published_date": "2026-11-20"
                                    },
                                    {
                                      "title": "Undated Hit",
                                      "url": "https://example.com/undated",
                                      "content": "No date.",
                                      "published_date": ""
                                    }
                                  ]
                                }
                                """)));

        List<WebSearchHit> hits = adapter("tavily-secret", "").fetchWebSearchHits();

        assertThat(hits)
                .hasSize(1)
                .extracting(WebSearchHit::url)
                .containsExactly("https://example.com/fresh");
    }

    @Test
    void degradesGracefullyWhenOnlyGeminiKeyIsConfigured() {
        wireMock.stubFor(post(urlEqualTo("/v1beta/models/gemini-2.5-flash:generateContent"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "candidates": [
                                    {
                                      "groundingMetadata": {
                                        "groundingChunks": [
                                          {
                                            "web": {
                                              "uri": "https://example.com/gemini-only",
                                              "title": "Gemini Only Hit"
                                            }
                                          }
                                        ],
                                        "groundingSupports": [
                                          {
                                            "segment": { "text": "Report from 2026-12-04." },
                                            "groundingChunkIndices": [0]
                                          }
                                        ]
                                      }
                                    }
                                  ]
                                }
                                """)));

        List<WebSearchHit> hits = adapter("", "gemini-secret").fetchWebSearchHits();

        assertThat(hits)
                .hasSize(1)
                .first()
                .satisfies(hit -> {
                    assertThat(hit.provider()).isEqualTo("gemini");
                    assertThat(hit.url()).isEqualTo("https://example.com/gemini-only");
                });
    }

    @Test
    void returnsEmptyListWithoutThrowingWhenBothKeysAreMissing() {
        List<WebSearchHit> hits = adapter("", "").fetchWebSearchHits();

        assertThat(hits).isEmpty();
    }

    @Test
    void degradesGracefullyWhenOneProviderFailsAndOtherSucceeds() {
        wireMock.stubFor(post(urlEqualTo("/search"))
                .willReturn(aResponse().withStatus(500).withBody("Internal Error")));
        wireMock.stubFor(post(urlEqualTo("/v1beta/models/gemini-2.5-flash:generateContent"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "candidates": [
                                    {
                                      "groundingMetadata": {
                                        "groundingChunks": [
                                          {
                                            "web": {
                                              "uri": "https://example.com/gemini-fallback",
                                              "title": "Gemini Fallback"
                                            }
                                          }
                                        ],
                                        "groundingSupports": [
                                          {
                                            "segment": { "text": "2026-12-04 update." },
                                            "groundingChunkIndices": [0]
                                          }
                                        ]
                                      }
                                    }
                                  ]
                                }
                                """)));

        List<WebSearchHit> hits = adapter("tavily-secret", "gemini-secret").fetchWebSearchHits();

        assertThat(hits).hasSize(1);
    }

    @Test
    void throwsWhenAllConfiguredProvidersFail() {
        wireMock.stubFor(post(urlEqualTo("/search"))
                .willReturn(aResponse().withStatus(500).withBody("Tavily down")));
        wireMock.stubFor(post(urlEqualTo("/v1beta/models/gemini-2.5-flash:generateContent"))
                .willReturn(aResponse().withStatus(500).withBody("Gemini down")));

        WebSearchAdapter webSearchAdapter = adapter("tavily-secret", "gemini-secret");

        assertThatThrownBy(webSearchAdapter::fetchWebSearchHits)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("All configured Web Search providers failed");
    }
}
