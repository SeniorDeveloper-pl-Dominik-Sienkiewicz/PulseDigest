package pl.seniordeveloper.pulsedigest.shared.infrastructure.http;

import com.github.tomakehurst.wiremock.WireMockServer;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Set;
import java.util.stream.Collectors;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExternalRestClientsTest {

    private static final Duration SHORT_READ_TIMEOUT = Duration.ofMillis(300);
    private static final int DELAY_PAST_THE_TIMEOUT_MILLIS = 1_500;

    private WireMockServer wireMock;
    private SimpleMeterRegistry registry;
    private RestClient client;

    @BeforeEach
    void setUp() {
        wireMock = new WireMockServer(wireMockConfig().dynamicPort());
        wireMock.start();
        registry = new SimpleMeterRegistry();
        Metrics.addRegistry(registry);
        client = ExternalRestClients.builder().baseUrl(wireMock.baseUrl()).build();
    }

    @AfterEach
    void tearDown() {
        Metrics.removeRegistry(registry);
        registry.close();
        wireMock.stop();
    }

    @Test
    void incrementsRetryCounterOnHttp5xx() {
        wireMock.stubFor(get(urlEqualTo("/flaky"))
                .willReturn(aResponse().withStatus(500)));

        assertThatRequestCompletes("/flaky");

        double total = retryCounterTotal();
        assertThat(total)
                .as("Three attempts produce two retry events plus one 'exhausted' marker")
                .isEqualTo(3.0);
    }

    @Test
    void incrementsRetryCounterOnHttp429() {
        wireMock.stubFor(get(urlEqualTo("/throttled"))
                .willReturn(aResponse().withStatus(429)));

        assertThatRequestCompletes("/throttled");

        assertThat(retryCounterTotal()).isGreaterThan(0.0);
    }

    @Test
    void doesNotIncrementRetryCounterOnSuccess() {
        wireMock.stubFor(get(urlEqualTo("/ok"))
                .willReturn(aResponse().withStatus(200).withBody("hello")));

        String body = client.get().uri("/ok").retrieve().body(String.class);
        assertThat(body).isEqualTo("hello");
        assertThat(retryCounterTotal()).isZero();
    }

    @Test
    void parsesRetryAfterDeltaSeconds() {
        assertThat(ExternalRestClients.parseRetryAfterMillis("2")).isEqualTo(2000L);
        assertThat(ExternalRestClients.parseRetryAfterMillis("0")).isZero();
    }

    @Test
    void parseRetryAfterReturnsNegativeForMissingOrInvalid() {
        assertThat(ExternalRestClients.parseRetryAfterMillis(null)).isNegative();
        assertThat(ExternalRestClients.parseRetryAfterMillis("   ")).isNegative();
        assertThat(ExternalRestClients.parseRetryAfterMillis("soon")).isNegative();
    }

    @Test
    void parsesRetryAfterHttpDateInTheFuture() {
        String future = DateTimeFormatter.RFC_1123_DATE_TIME.format(
                ZonedDateTime.now(ZoneOffset.UTC).plusSeconds(30));

        long millis = ExternalRestClients.parseRetryAfterMillis(future);

        assertThat(millis).isBetween(25_000L, 31_000L);
    }

    @Test
    void honorsRetryAfterHeaderOnThrottledResponse() {
        wireMock.stubFor(get(urlEqualTo("/retry-after"))
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "0")));

        assertThatRequestCompletes("/retry-after");

        assertThat(retryCounterTotal()).isGreaterThan(0.0);
    }

    @Test
    void doesNotRetryA429WhoseBodySaysTheBudgetIsDepleted() {
        // QuotaErrors already treats any 429 as terminal; the transport retrying it three times
        // first just burned round-trips and backoff against an account that cannot recover.
        wireMock.stubFor(get(urlEqualTo("/depleted")).willReturn(aResponse()
                .withStatus(429)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"error\":{\"code\":\"insufficient_quota\"}}")));

        assertThatRequestCompletes("/depleted");

        wireMock.verify(1, getRequestedFor(urlEqualTo("/depleted")));
    }

    @Test
    void stillRetriesA429ThatIsOnlyThrottlingUs() {
        wireMock.stubFor(get(urlEqualTo("/throttled-plain")).willReturn(aResponse().withStatus(429)));

        assertThatRequestCompletes("/throttled-plain");

        wireMock.verify(3, getRequestedFor(urlEqualTo("/throttled-plain")));
    }

    @Test
    void aDepletedBudgetResponseStillHandsItsBodyToTheCaller() {
        // The adapters classify by exception message, which RestClient builds from the body — so
        // reading the body to classify must not consume it.
        wireMock.stubFor(get(urlEqualTo("/depleted-body")).willReturn(aResponse()
                .withStatus(429)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"error\":{\"code\":\"insufficient_quota\"}}")));

        org.assertj.core.api.Assertions
                .assertThatThrownBy(() -> client.get().uri("/depleted-body").retrieve().body(String.class))
                .hasMessageContaining("insufficient_quota");
    }

    @Test
    void anUnkeyedPostIsSentOnceEvenWhenTheServerFails() {
        // A POST without an idempotency key may already have taken effect when its response is
        // lost or fails; sending it again is how one digest edition reached the inbox twice.
        wireMock.stubFor(post(urlEqualTo("/emails")).willReturn(aResponse().withStatus(500)));

        assertThatPostCompletes("/emails", null);

        wireMock.verify(1, postRequestedFor(urlEqualTo("/emails")));
    }

    @Test
    void aKeyedPostIsRetriedWithTheSameKeyOnEveryAttempt() {
        wireMock.stubFor(post(urlEqualTo("/emails")).willReturn(aResponse().withStatus(500)));

        assertThatPostCompletes("/emails", "2026-12-03/digest");

        wireMock.verify(3, postRequestedFor(urlEqualTo("/emails"))
                .withHeader("Idempotency-Key", equalTo("2026-12-03/digest")));
    }

    @Test
    void aKeyedPostIsRetriedWhileTheSameKeyIsStillInFlight() {
        // Resend answers 409 concurrent_idempotent_requests while the first request with the key is
        // still being processed — the usual sight after a read timeout — and documents it as safe
        // to retry: the next attempt returns the original result instead of a second message.
        wireMock.stubFor(post(urlEqualTo("/emails")).inScenario("in-flight")
                .whenScenarioStateIs(STARTED)
                .willReturn(aResponse().withStatus(409)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"statusCode\":409,\"name\":\"concurrent_idempotent_requests\"}"))
                .willSetStateTo("processed"));
        wireMock.stubFor(post(urlEqualTo("/emails")).inScenario("in-flight")
                .whenScenarioStateIs("processed")
                .willReturn(aResponse().withStatus(200).withBody("{\"id\":\"email-1\"}")));

        int status = client.post().uri("/emails").header("Idempotency-Key", "2026-12-03/digest")
                .body("{}").exchange((request, response) -> response.getStatusCode().value());

        assertThat(status).as("the retry returns the original result").isEqualTo(200);
        wireMock.verify(2, postRequestedFor(urlEqualTo("/emails")));
    }

    @Test
    void anUnkeyedPostThatTimesOutIsSentOnceAndRethrowsTheOriginalError() {
        wireMock.stubFor(post(urlEqualTo("/emails")).willReturn(aResponse()
                .withStatus(200).withFixedDelay(DELAY_PAST_THE_TIMEOUT_MILLIS)));
        RestClient impatient = ExternalRestClients.builder(SHORT_READ_TIMEOUT).baseUrl(wireMock.baseUrl()).build();

        assertThatThrownBy(() -> impatient.post().uri("/emails").body("{}").retrieve().toBodilessEntity())
                .isInstanceOf(ResourceAccessException.class)
                .hasRootCauseInstanceOf(HttpTimeoutException.class);

        wireMock.verify(1, postRequestedFor(urlEqualTo("/emails")));
        assertThat(retryReasons()).noneMatch(reason -> reason.startsWith("exhausted_"));
    }

    @Test
    void aKeyedPostThatTimesOutIsRetriedWithTheSameKeyAndReturnsTheSecondResponse() {
        wireMock.stubFor(post(urlEqualTo("/emails")).inScenario("timeout")
                .whenScenarioStateIs(STARTED)
                .willReturn(aResponse().withStatus(200).withFixedDelay(DELAY_PAST_THE_TIMEOUT_MILLIS))
                .willSetStateTo("answered"));
        wireMock.stubFor(post(urlEqualTo("/emails")).inScenario("timeout")
                .whenScenarioStateIs("answered")
                .willReturn(aResponse().withStatus(200).withBody("{\"id\":\"email-1\"}")));
        RestClient impatient = ExternalRestClients.builder(SHORT_READ_TIMEOUT).baseUrl(wireMock.baseUrl()).build();

        String body = impatient.post().uri("/emails").header("Idempotency-Key", "2026-12-03/digest")
                .body("{}").retrieve().body(String.class);

        assertThat(body).isEqualTo("{\"id\":\"email-1\"}");
        wireMock.verify(2, postRequestedFor(urlEqualTo("/emails"))
                .withHeader("Idempotency-Key", equalTo("2026-12-03/digest")));
    }

    @Test
    void aKeyedPostRejectedAsAnInvalidIdempotentRequestIsSentOnce() {
        // The key was already used with a different body: no retry can change that answer.
        wireMock.stubFor(post(urlEqualTo("/emails")).willReturn(aResponse().withStatus(409)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"statusCode\":409,\"name\":\"invalid_idempotent_request\"}")));

        int status = client.post().uri("/emails").header("Idempotency-Key", "2026-12-03/digest")
                .body("{}").exchange((request, response) -> response.getStatusCode().value());

        assertThat(status).isEqualTo(409);
        wireMock.verify(1, postRequestedFor(urlEqualTo("/emails")));
    }

    @Test
    void aKeyedPostStillInFlightOnEveryAttemptMakesThreeAttemptsAndReturnsTheLastConflict() {
        wireMock.stubFor(post(urlEqualTo("/emails")).willReturn(aResponse().withStatus(409)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"statusCode\":409,\"name\":\"concurrent_idempotent_requests\"}")));

        String body = client.post().uri("/emails").header("Idempotency-Key", "2026-12-03/digest")
                .body("{}").exchange((request, response) -> {
                    assertThat(response.getStatusCode().value()).isEqualTo(409);
                    return new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);
                });

        assertThat(body).contains("concurrent_idempotent_requests");
        wireMock.verify(3, postRequestedFor(urlEqualTo("/emails")));
        assertThat(retryReasons()).containsExactlyInAnyOrder("http_409", "exhausted_409");
    }

    @Test
    void anUnkeyedPostWithADepletedBudgetIsSentOnceAndRecordsOnlyTheDepletedBudget() {
        wireMock.stubFor(post(urlEqualTo("/v1/chat/completions")).willReturn(aResponse()
                .withStatus(429)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"error\":{\"code\":\"insufficient_quota\"}}")));

        assertThatPostCompletes("/v1/chat/completions", null);

        wireMock.verify(1, postRequestedFor(urlEqualTo("/v1/chat/completions")));
        assertThat(retryReasons()).containsExactly("budget_depleted");
    }

    private void assertThatPostCompletes(String path, String idempotencyKey) {
        try {
            RestClient.RequestBodySpec request = client.post().uri(path);
            if (idempotencyKey != null) {
                request.header("Idempotency-Key", idempotencyKey);
            }
            request.body("{}").retrieve().toBodilessEntity();
        } catch (RuntimeException _) {
            // status-based exceptions from the final response do not block request-count assertions
        }
    }

    private void assertThatRequestCompletes(String path) {
        try {
            client.get().uri(path).retrieve().toBodilessEntity();
        } catch (RuntimeException _) {
            // status-based exceptions from the final response do not block metric assertions
        }
    }

    private Set<String> retryReasons() {
        return registry.find("http.client.retries").counters().stream()
                .filter(counter -> counter.count() > 0)
                .map(counter -> counter.getId().getTag("reason"))
                .collect(Collectors.toSet());
    }

    private double retryCounterTotal() {
        return registry.find("http.client.retries").counters().stream()
                .mapToDouble(Counter::count)
                .sum();
    }
}
