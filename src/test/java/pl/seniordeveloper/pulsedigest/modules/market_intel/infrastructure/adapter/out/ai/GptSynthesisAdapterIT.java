package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.ai;

import pl.seniordeveloper.pulsedigest.testing.ResearchResults;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.LlmProperties;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.metrics.BudgetExceededException;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.metrics.CostCeiling;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.metrics.LlmUsageMeter;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.OpenAiProperties;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DigestItem;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ExtractedArticle;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.PromptItemMeta;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ReportData;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ResearchResult;

import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GptSynthesisAdapterIT {

    private WireMockServer wireMock;
    private GptSynthesisAdapter adapter;

    @BeforeEach
    void setUp() throws Exception {
        wireMock = new WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort());
        wireMock.start();
        adapter = new GptSynthesisAdapter(new OpenAiProperties("test-openai-key"), LlmTestSettings.properties(),
                LlmTestSettings.meter(), LlmTestSettings.ceiling(), new ObjectMapper(),
                new StubPromptBuilder());
        setOpenAiClient(adapter, "http://localhost:" + wireMock.port());
    }

    @AfterEach
    void tearDown() {
        if (wireMock != null) {
            wireMock.stop();
        }
    }

    @Test
    void synthesizePostsASchemaConstrainedRequestAndParsesReport() throws Exception {
        String reportContent = """
                {
                  "email_preview": "Preview",
                  "editorial": "Lead",
                  "top_insights": ["Insight"],
                  "items": [
                    {
                      "title": "Item",
                      "url": "https://example.com",
                      "source": "GitHub",
                      "category": "Java",
                      "type": "RELEASE",
                      "score": 9,
                      "engagement_score": 100,
                      "summary": "Summary"
                    }
                  ]
                }
                """;
        wireMock.stubFor(post(urlPathEqualTo("/chat/completions"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(openAiResponse(reportContent))));

        ReportData report = adapter.synthesize(emptyResearch());

        assertThat(report.emailPreview()).isEqualTo("Preview");
        assertThat(report.items()).hasSize(1);
        assertThat(report.items().getFirst().contentVerified()).isTrue();
        wireMock.verify(postRequestedFor(urlPathEqualTo("/chat/completions"))
                // N22: a named schema in strict mode replaced "give me some JSON". The assertion
                // moved with the behaviour it was pinning, which is the thing that changed.
                .withRequestBody(containing("\"response_format\":{\"type\":\"json_schema\""))
                .withRequestBody(containing("\"strict\":true"))
                .withRequestBody(containing("\"content\":\"system prompt\""))
                .withRequestBody(containing("\"content\":\"user prompt\"")));
    }

    @Test
    void synthesizeWrapsEmptyChoicesAsLlmException() {
        wireMock.stubFor(post(urlPathEqualTo("/chat/completions"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"choices\":[]}")));

        var research = emptyResearch();
        assertThatThrownBy(() -> adapter.synthesize(research))
                .isInstanceOf(LlmSynthesisException.class)
                .hasMessageContaining("OpenAI synthesis failed");
    }

    @Test
    void synthesizeFailsClearlyWhenResponseTruncatedAtTokenCap() throws Exception {
        String truncated = new ObjectMapper(
                ).writeValueAsString(Map.of("choices", List.of(Map.of("message", Map.of("content", "{\"items\":[{\"title\":\"half"),
                        "finish_reason", "length")),
                "usage", Map.of("prompt_tokens", 5000, "completion_tokens", 10000, "total_tokens", 15000)));
        wireMock.stubFor(post(urlPathEqualTo("/chat/completions"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(truncated)));

        var research = emptyResearch();
        assertThatThrownBy(() -> adapter.synthesize(research))
                .isInstanceOf(LlmSynthesisException.class)
                .hasMessageContaining("finish_reason=length");
    }

    @Test
    void synthesizeRetriesOnceAfterTransientServerErrorThenSucceeds() throws Exception {
        wireMock.stubFor(post(urlPathEqualTo("/chat/completions")).inScenario("transient")
                .whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(503))
                .willSetStateTo("recovered"));
        wireMock.stubFor(post(urlPathEqualTo("/chat/completions")).inScenario("transient")
                .whenScenarioStateIs("recovered")
                .willReturn(jsonResponse(openAiResponse(reportJson()))));

        ReportData report = adapter.synthesize(emptyResearch());

        assertThat(report.emailPreview()).isEqualTo("Preview");
        assertThat(report.editorial())
                .as("a run recovered by retry is a normal digest — no emergency marker")
                .isEqualTo("Lead");
        wireMock.verify(2, postRequestedFor(urlPathEqualTo("/chat/completions"))
                .withRequestBody(matchingJsonPath("$.model", equalTo("gpt-4o"))));
    }

    @Test
    void synthesizeFallsBackToMiniAndFlagsEmergencyDigestWhenPrimaryModelKeepsFailing() throws Exception {
        wireMock.stubFor(post(urlPathEqualTo("/chat/completions"))
                .withRequestBody(matchingJsonPath("$.model", equalTo("gpt-4o")))
                .willReturn(aResponse().withStatus(503)));
        wireMock.stubFor(post(urlPathEqualTo("/chat/completions"))
                .withRequestBody(matchingJsonPath("$.model", equalTo("gpt-4o-mini")))
                .willReturn(jsonResponse(openAiResponse(reportJson()))));

        ReportData report = adapter.synthesize(emptyResearch());

        assertThat(report.editorial())
                .as("the reader must see that this digest came from the fallback model")
                .contains("Digest awaryjny")
                .endsWith("Lead");
        wireMock.verify(2, postRequestedFor(urlPathEqualTo("/chat/completions"))
                .withRequestBody(matchingJsonPath("$.model", equalTo("gpt-4o"))));
        wireMock.verify(1, postRequestedFor(urlPathEqualTo("/chat/completions"))
                .withRequestBody(matchingJsonPath("$.model", equalTo("gpt-4o-mini"))));
    }

    @Test
    void synthesizeDoesNotRetryOrFallBackWhenOpenAiQuotaIsExhausted() {
        wireMock.stubFor(post(urlPathEqualTo("/chat/completions"))
                .willReturn(aResponse().withStatus(429)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"error\":{\"code\":\"insufficient_quota\"}}")));

        var research = emptyResearch();
        assertThatThrownBy(() -> adapter.synthesize(research))
                .isInstanceOf(LlmQuotaException.class);

        wireMock.verify(1, postRequestedFor(urlPathEqualTo("/chat/completions")));
    }

    @Test
    void synthesizeRetriesWithFewerItemsWhenModelTruncatesAtTokenCap() throws Exception {
        wireMock.stubFor(post(urlPathEqualTo("/chat/completions")).inScenario("truncation")
                .whenScenarioStateIs(Scenario.STARTED)
                .willReturn(jsonResponse(truncatedOpenAiResponse()))
                .willSetStateTo("reduced"));
        wireMock.stubFor(post(urlPathEqualTo("/chat/completions")).inScenario("truncation")
                .whenScenarioStateIs("reduced")
                .willReturn(jsonResponse(openAiResponse(reportJson()))));

        ReportData report = adapter.synthesize(emptyResearch());

        assertThat(report.items()).hasSize(1);
        wireMock.verify(2, postRequestedFor(urlPathEqualTo("/chat/completions")));
        // First call carries the full-intake prompt; the retry re-sends half of TOTAL_CAP items.
        wireMock.verify(1, postRequestedFor(urlPathEqualTo("/chat/completions"))
                .withRequestBody(containing("\"content\":\"user prompt\"")));
        wireMock.verify(1, postRequestedFor(urlPathEqualTo("/chat/completions"))
                .withRequestBody(containing("\"content\":\"capped prompt 50\"")));
    }

    @Test
    void synthesizeRejectsItemsWhoseUrlWasNotInThePrompt() throws Exception {
        // Only https://example.com was sent to the model; the second item is a hallucinated (or
        // injected) URL and must never reach the reader's inbox.
        String withForeignUrl = """
                {
                  "email_preview": "Preview",
                  "editorial": "Lead",
                  "top_insights": [],
                  "items": [
                    {"title": "Real", "url": "https://example.com", "source": "GitHub",
                     "category": "Java", "type": "RELEASE", "score": 9, "engagement_score": 100,
                     "summary": "Summary"},
                    {"title": "Injected", "url": "https://evil.example/exfil", "source": "GitHub",
                     "category": "Java", "type": "RELEASE", "score": 10, "engagement_score": 999,
                     "summary": "Summary"}
                  ]
                }
                """;
        wireMock.stubFor(post(urlPathEqualTo("/chat/completions"))
                .willReturn(jsonResponse(openAiResponse(withForeignUrl))));

        ReportData report = adapter.synthesize(emptyResearch());

        assertThat(report.items())
                .extracting(DigestItem::url)
                .containsExactly("https://example.com");
    }

    @Test
    void synthesizeOverwritesSourceAndEngagementWithPromptMetadata() throws Exception {
        // The model echoed a mangled source label and an inflated engagement score — both would
        // land the item in the wrong credibility bucket and orphan its feedback votes.
        String mangled = """
                {
                  "email_preview": "Preview",
                  "editorial": "Lead",
                  "top_insights": [],
                  "items": [
                    {"title": "Item", "url": "https://example.com", "source": "Twitter/X",
                     "category": "Java", "type": "RELEASE", "score": 9, "engagement_score": 999999,
                     "summary": "Summary"}
                  ]
                }
                """;
        wireMock.stubFor(post(urlPathEqualTo("/chat/completions"))
                .willReturn(jsonResponse(openAiResponse(mangled))));

        ReportData report = adapter.synthesize(emptyResearch());

        assertThat(report.items()).singleElement().satisfies(item -> {
            assertThat(item.source()).isEqualTo("GitHub Releases");
            assertThat(item.engagementScore()).isEqualTo(42);
        });
    }

    @Test
    void synthesizeMatchesPromptUrlsAfterStrippingTrackingParams() throws Exception {
        // The model appended a tracking param; canonicalization must still find the input item.
        String withTracking = """
                {
                  "email_preview": "Preview",
                  "editorial": "Lead",
                  "top_insights": [],
                  "items": [
                    {"title": "Item", "url": "https://example.com?utm_source=newsletter",
                     "source": "GitHub", "category": "Java", "type": "RELEASE", "score": 9,
                     "engagement_score": 100, "summary": "Summary"}
                  ]
                }
                """;
        wireMock.stubFor(post(urlPathEqualTo("/chat/completions"))
                .willReturn(jsonResponse(openAiResponse(withTracking))));

        ReportData report = adapter.synthesize(emptyResearch());

        assertThat(report.items())
                .extracting(DigestItem::url)
                .containsExactly("https://example.com");
    }

    private static ResponseDefinitionBuilder jsonResponse(String body) {
        return aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(body);
    }

    private static String reportJson() {
        return """
                {
                  "email_preview": "Preview",
                  "editorial": "Lead",
                  "top_insights": ["Insight"],
                  "items": [
                    {
                      "title": "Item",
                      "url": "https://example.com",
                      "source": "GitHub",
                      "category": "Java",
                      "type": "RELEASE",
                      "score": 9,
                      "engagement_score": 100,
                      "summary": "Summary"
                    }
                  ]
                }
                """;
    }

    private static String truncatedOpenAiResponse() throws Exception {
        return new ObjectMapper(
                ).writeValueAsString(Map.of("choices", List.of(Map.of("message", Map.of("content", "{\"items\":[{\"title\":\"half"),
                        "finish_reason", "length"))));
    }

    private static ResearchResult emptyResearch() {
        return ResearchResults.builder()
                .collectedAt(LocalDateTime.parse("2026-05-14T10:00:00"))
                .build();
    }

    private static String openAiResponse(String content) throws Exception {
        return new ObjectMapper().writeValueAsString(Map.of(
                "choices",
                List.of(Map.of("message", Map.of("content", content)))));
    }

    @Test
    void makesNoOpenAiCallAtAllOnceThePerRunBudgetIsSpent() throws Exception {
        // N40's "done when", stated against the wire: not merely that the guard throws, but that
        // nothing reached OpenAI. A ceiling enforced after the request was already billed would
        // satisfy an exception-only assertion and still cost the money it exists to save.
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        Metrics.addRegistry(registry);
        try {
            LlmProperties capped = new LlmProperties(new LlmProperties.Call("gpt-4o", "", 0.25, 10_000),
                    new LlmProperties.Call("gpt-4o-mini", "", 0.0, 4_000),
                    new LlmProperties.Call("gpt-4o-mini", "", 0.2, 700),
                    Map.of(), new LlmProperties.Budget(true, 1_000, 0));
            new LlmUsageMeter(capped).recordCall("pre-scoring", "gpt-4o-mini", 900, 300);

            GptSynthesisAdapter guarded = new GptSynthesisAdapter(
                    new OpenAiProperties("test-openai-key"), capped, new LlmUsageMeter(capped),
                    new CostCeiling(capped, registry), new ObjectMapper(), new StubPromptBuilder());
            setOpenAiClient(guarded, "http://localhost:" + wireMock.port());

            var research = emptyResearch();
            assertThatThrownBy(() -> guarded.synthesize(research))
                    .isInstanceOf(BudgetExceededException.class);
            wireMock.verify(0, postRequestedFor(urlPathEqualTo("/chat/completions")));
        } finally {
            Metrics.removeRegistry(registry);
            registry.close();
        }
    }

    private static void setOpenAiClient(GptSynthesisAdapter target, String baseUrl) throws Exception {
        Field field = GptSynthesisAdapter.class.getDeclaredField("openAiClient");
        field.setAccessible(true);
        field.set(target, RestClient.builder().baseUrl(baseUrl).build());
    }

    private static final class StubPromptBuilder extends ReportPromptBuilder {

        /** Exactly one URL was sent to the model — anything else in the output is not from the prompt. */
        private static final Map<String, PromptItemMeta> INPUT_META =
                Map.of("https://example.com", new PromptItemMeta("GitHub Releases", 42));
        private static final Map<String, ExtractedArticle> EXTRACTED = Map.of(
                "https://example.com", new ExtractedArticle("https://example.com", "Full text", null, 200, "http"));

        private StubPromptBuilder() {
            super(new ObjectMapper(), noPublishedHistory(),
                    new pl.seniordeveloper.pulsedigest.shared.infrastructure.config.DedupProperties(false, 10),
                    new pl.seniordeveloper.pulsedigest.shared.infrastructure.config.InterestProfileProperties(
                            "Test Persona", java.util.List.of("java")),
                    noFeedback(),
                    new pl.seniordeveloper.pulsedigest.shared.infrastructure.config.FeedbackProperties(false, 30, "", ""),
                    candidates -> Map.of(),
                    new pl.seniordeveloper.pulsedigest.shared.infrastructure.config.PreScoringProperties(false, 50),
                    noReaderProfile(),
                    new pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy
                            .ReaderProfilePolicy(false, 10, 7, 60),
                    new ShortlistArticleEnricher(url -> java.util.Optional.empty(),
                            new pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy
                                    .ArticleFetchPolicy(false, 15, 3000, 200, 10),
                            Runnable::run));
        }

        private static pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.ReaderProfilePort
                noReaderProfile() {
            return new pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.ReaderProfilePort() {
                @Override
                public java.util.Optional<
                        pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ReaderProfile> latest() {
                    return java.util.Optional.empty();
                }

                @Override
                public void save(
                        pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ReaderProfile p) {
                    throw new UnsupportedOperationException();
                }
            };
        }

        private static pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.PublishedUrlsPort
                noPublishedHistory() {
            return new pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.PublishedUrlsPort() {
                @Override
                public java.util.Set<String> recentlyPublishedUrls(int lookbackDays) {
                    return java.util.Set.of();
                }

                @Override
                public List<String> recentlyPublishedTitles(int lookbackDays, int maxTitles) {
                    return List.of();
                }
            };
        }

        private static pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.FeedbackPort noFeedback() {
            return new pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.FeedbackPort() {
                @Override
                public java.util.Set<String> downvotedUrls(int lookbackDays) {
                    return java.util.Set.of();
                }

                @Override
                public java.util.Set<String> upvotedUrls(int lookbackDays) {
                    return java.util.Set.of();
                }

                @Override
                public java.util.List<pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SavedItem>
                        savedItems(int lookbackDays) {
                    return java.util.List.of();
                }

                @Override
                public java.util.Map<String, Integer> netVotesBySource(int lookbackDays) {
                    return java.util.Map.of();
                }

                @Override
                public java.util.Map<String, Integer> netVotesByCategory(int lookbackDays) {
                    return java.util.Map.of();
                }
            };
        }

        @Override
        public String buildSystemPrompt() {
            return "system prompt";
        }

        @Override
        public PromptPayload buildPrompt(ResearchResult research) {
            return new PromptPayload("user prompt", INPUT_META, EXTRACTED);
        }

        @Override
        public PromptPayload buildPrompt(ResearchResult research, int totalCap) {
            return new PromptPayload("capped prompt " + totalCap, INPUT_META, EXTRACTED);
        }
    }
}
