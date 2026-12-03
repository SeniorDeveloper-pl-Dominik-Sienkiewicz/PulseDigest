package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email;

import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.SectionsPolicy;

import pl.seniordeveloper.pulsedigest.testing.ResearchResults;

import pl.seniordeveloper.pulsedigest.testing.TestModels;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.ThinWeekProperties;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DeliveryKey;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.PredictionScoreboard;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.QuotaAlert;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.EmailDeliveryReceipt;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ReportData;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ResearchResult;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.Retrospective;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.EmailProperties;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ResendEmailAdapterIT {

    private static final DeliveryKey DIGEST_KEY = DeliveryKey.digest(LocalDate.parse("2026-12-03"));
    private static final DeliveryKey ALERT_KEY = DeliveryKey.failureAlert(LocalDate.parse("2026-12-03"), "job-1");

    private WireMockServer wireMock;

    @BeforeEach
    void setUp() {
        wireMock = new WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort());
        wireMock.start();
    }

    @AfterEach
    void tearDown() {
        if (wireMock != null) {
            wireMock.stop();
        }
    }

    @Test
    void sendPostsEmailPayloadAndReturnsReceipt() throws Exception {
        wireMock.stubFor(post(urlPathEqualTo("/emails"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"email-1\"}")));

        ResendEmailAdapter adapter = adapter(emailProperties("resend-key", "from@example.com", "to@example.com"));

        EmailDeliveryReceipt receipt = adapter.send(report(), emptyResearch(), DIGEST_KEY);

        assertThat(receipt.provider()).isEqualTo("resend");
        assertThat(receipt.responseBody()).contains("email-1");
        wireMock.verify(postRequestedFor(urlPathEqualTo("/emails"))
                .withHeader("Authorization", containing("Bearer resend-key"))
                .withRequestBody(containing("\"from\":\"from@example.com\""))
                .withRequestBody(containing("\"to\":[\"to@example.com\"]"))
                .withRequestBody(containing("PulseDigest"))
                .withRequestBody(containing("Item")));
    }

    @Test
    void sendsBothPartsSoTheMessageIsMultipartAlternative() throws Exception {
        // N14. The builder having a text renderer proves nothing if the payload never carries it —
        // and a message with no text part is a spam-filter signal regardless of what the HTML says.
        wireMock.stubFor(post(urlPathEqualTo("/emails"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"email-1\"}")));

        adapter(emailProperties("resend-key", "from@example.com", "to@example.com"))
                .send(report(), emptyResearch(), DIGEST_KEY);

        wireMock.verify(postRequestedFor(urlPathEqualTo("/emails"))
                .withRequestBody(matchingJsonPath("$.html"))
                .withRequestBody(matchingJsonPath("$.text")));
    }

    @Test
    void theAlertCarriesNoTextPart() {
        // Deliberate, not an oversight: the alert is six lines whose only job is to arrive, and a
        // second renderer for it would be two things to keep in step for no reader.
        wireMock.stubFor(post(urlPathEqualTo("/emails"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"email-2\"}")));

        assertThatCode(() -> adapter(emailProperties("resend-key", "from@example.com", "to@example.com"))
                .sendQuotaAlert(new QuotaAlert(java.util.List.of("OpenAI"), "out of credits"), ALERT_KEY))
                .doesNotThrowAnyException();

        wireMock.verify(postRequestedFor(urlPathEqualTo("/emails"))
                .withRequestBody(matchingJsonPath("$.html")));
        assertThat(wireMock.getAllServeEvents().getFirst().getRequest().getBodyAsString())
                .doesNotContain("\"text\"");
    }

    @Test
    void sendFailsFastWhenConfigIsMissingAndWrapsProviderFailure() throws Exception {
        ResendEmailAdapter missingConfig = adapter(emailProperties("", "from@example.com", "to@example.com"));
        var report = report();
        var research = emptyResearch();
        assertThatThrownBy(() -> missingConfig.send(report, research, DIGEST_KEY))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Email not configured");

        wireMock.stubFor(post(urlPathEqualTo("/emails"))
                .willReturn(aResponse().withStatus(500).withBody("boom")));
        ResendEmailAdapter providerFailure = adapter(emailProperties("resend-key", "from@example.com", "to@example.com"));

        assertThatThrownBy(() -> providerFailure.send(report, research, DIGEST_KEY))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Failed to send email via Resend");
    }

    @Test
    void aSendRetriedAfterAServerErrorCarriesOneIdempotencyKeyOnEveryAttempt() throws Exception {
        // The double send: Resend may already have accepted a message whose response failed. A retry
        // is only safe when Resend can recognise it as the same message, by its idempotency key.
        wireMock.stubFor(post(urlPathEqualTo("/emails")).inScenario("flaky")
                .whenScenarioStateIs(STARTED)
                .willReturn(aResponse().withStatus(500))
                .willSetStateTo("recovered"));
        wireMock.stubFor(post(urlPathEqualTo("/emails")).inScenario("flaky")
                .whenScenarioStateIs("recovered")
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"email-1\"}")));

        adapter(emailProperties("resend-key", "from@example.com", "to@example.com"))
                .send(report(), emptyResearch(), DIGEST_KEY);

        wireMock.verify(2, postRequestedFor(urlPathEqualTo("/emails"))
                .withHeader("Idempotency-Key", matching(".+")));
        assertThat(wireMock.getAllServeEvents())
                .extracting(event -> event.getRequest().getHeader("Idempotency-Key"))
                .containsOnly(wireMock.getAllServeEvents().getFirst().getRequest().getHeader("Idempotency-Key"));
    }

    @Test
    void theDigestIsPostedWithTheKeyItWasGiven() {
        stubAcceptedSend();

        adapter(emailProperties("resend-key", "from@example.com", "to@example.com"))
                .send(report(), emptyResearch(), DIGEST_KEY);

        wireMock.verify(1, postRequestedFor(urlPathEqualTo("/emails"))
                .withHeader("Idempotency-Key", equalTo("2026-12-03/digest")));
    }

    @Test
    void theFailureAlertIsPostedWithTheKeyItWasGiven() {
        stubAcceptedSend();

        adapter(emailProperties("resend-key", "from@example.com", "to@example.com"))
                .sendQuotaAlert(new QuotaAlert(List.of("OpenAI"), "out of credits"), ALERT_KEY);

        wireMock.verify(1, postRequestedFor(urlPathEqualTo("/emails"))
                .withHeader("Idempotency-Key", equalTo("2026-12-03/alert/job-1")));
    }

    @Test
    void theRetrospectiveIsPostedWithTheKeyItWasGiven() {
        stubAcceptedSend();
        LocalDate from = LocalDate.parse("2026-09-04");
        LocalDate to = LocalDate.parse("2026-12-03");

        adapter(emailProperties("resend-key", "from@example.com", "to@example.com"))
                .sendRetrospective(retrospective(from, to), DeliveryKey.retrospective(from, to));

        wireMock.verify(1, postRequestedFor(urlPathEqualTo("/emails"))
                .withHeader("Idempotency-Key", equalTo("2026-09-04..2026-12-03/retrospective")));
    }

    @Test
    void aKeyReusedWithADifferentBodyIsReportedAsSuchAndNothingIsSentAgain() {
        wireMock.stubFor(post(urlPathEqualTo("/emails"))
                .willReturn(aResponse().withStatus(409)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"statusCode\":409,\"name\":\"invalid_idempotent_request\","
                                + "\"message\":\"Same idempotency key used with a different request payload.\"}")));
        ResendEmailAdapter adapter = adapter(emailProperties("resend-key", "from@example.com", "to@example.com"));
        var report = report();
        var research = emptyResearch();

        assertThatThrownBy(() -> adapter.send(report, research, DIGEST_KEY))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("invalid_idempotent_request")
                .hasMessageContaining("2026-12-03/digest")
                .hasMessageContaining("already used with a different body")
                .hasMessageContaining("nothing was sent again")
                .hasMessageNotContaining("to@example.com");
        wireMock.verify(1, postRequestedFor(urlPathEqualTo("/emails")));
    }

    @Test
    void aSendStillInFlightAfterEveryAttemptIsReportedAsSuch() {
        wireMock.stubFor(post(urlPathEqualTo("/emails"))
                .willReturn(aResponse().withStatus(409)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"statusCode\":409,\"name\":\"concurrent_idempotent_requests\","
                                + "\"message\":\"Same idempotency key used while the original request is still in progress.\"}")));
        ResendEmailAdapter adapter = adapter(emailProperties("resend-key", "from@example.com", "to@example.com"));
        var report = report();
        var research = emptyResearch();

        assertThatThrownBy(() -> adapter.send(report, research, DIGEST_KEY))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("concurrent_idempotent_requests")
                .hasMessageContaining("2026-12-03/digest")
                .hasMessageContaining("still in flight")
                .hasMessageNotContaining("to@example.com");
        wireMock.verify(3, postRequestedFor(urlPathEqualTo("/emails")));
    }

    private void stubAcceptedSend() {
        wireMock.stubFor(post(urlPathEqualTo("/emails"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"email-1\"}")));
    }

    private ResendEmailAdapter adapter(EmailProperties emailProperties) {
        ResendEmailAdapter adapter = new ResendEmailAdapter(new ObjectMapper(),
                new ReportEmailBuilder(
                        new pl.seniordeveloper.pulsedigest.shared.infrastructure.config.FeedbackProperties(false, 30, "", ""),
                        new ThinWeekProperties(false, 3),
                new SectionsPolicy(java.util.Set.of())),
                new AlertEmailBuilder(), new PlainTextDigestBuilder(new ThinWeekProperties(false, 3)),
                new RetrospectiveEmailBuilder(), emailProperties);
        adapter.connectTo("http://localhost:" + wireMock.port());
        return adapter;
    }

    private static EmailProperties emailProperties(String apiKey, String from, String to) {
        return new EmailProperties(apiKey, from, to);
    }

    private static ReportData report() {
        return new ReportData(
                "Preview",
                "Editorial",
                List.of("Insight"),
                List.of(TestModels.digestItem(
                        "Item",
                        "https://example.com",
                        "GitHub",
                        "Java",
                        "RELEASE",
                        9,
                        100,
                        "Summary",
                        "Why it matters")));
    }

    private static Retrospective retrospective(LocalDate from, LocalDate to) {
        return new Retrospective(from, to, 26, new PredictionScoreboard(List.of(), 90, 30),
                List.of(), List.of(), List.of());
    }

    private static ResearchResult emptyResearch() {
        return ResearchResults.builder()
                .collectedAt(LocalDateTime.parse("2026-05-14T10:00:00"))
                .build();
    }
}
