package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.dataset;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.web.client.RestClient;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.JepUpdate;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.OpenJdkProperties;

import java.lang.reflect.Field;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * JEP status lives in the JDK Bug System, not in commit messages: a commit says "Implement JEP 547",
 * never "Integrated", which is why the commit-based adapter found nothing in any edition.
 */
class OpenJdkJepAdapterTest {

    private static final DateTimeFormatter JIRA_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ");
    private static final OpenJdkProperties PROPS = new OpenJdkProperties(
            "https://bugs.openjdk.org", 10,
            List.of("Candidate", "Proposed to Target", "Targeted", "Integrated", "Delivered"));

    private final List<URI> requested = new ArrayList<>();

    /**
     * Given JEPs updated in the window, when the adapter reads them, then it reports each JEP whose
     * status moved inside the window to a relevant status, with its latest such status.
     */
    @Test
    void reportsJepsWhoseStatusChangedInsideTheWindow() throws Exception {
        String body = search(
                issue("547", "JEP 547: Lazy Constants (Fourth Preview)",
                        history(48, status("Proposed to Target", "Targeted")),
                        history(24, status("Targeted", "Integrated"))),
                issue("548", "JEP 548: Vector API (Thirteenth Incubator)",
                        history(30, status("Candidate", "Proposed to Target"))),
                issue("537", "JEP 537: Vector API (Twelfth Incubator)"),
                issue("475", "JEP 475: Late Barrier Expansion for G1",
                        history(24 * 30, status("Targeted", "Integrated"))),
                issue(null, "Primitive Types in Patterns (Sixth Preview)",
                        history(10, status("Draft", "Candidate"))));

        List<JepUpdate> updates = adapterServing(body).fetchJepUpdates();

        assertThat(updates).extracting(JepUpdate::jepId, JepUpdate::status, JepUpdate::title, JepUpdate::url)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("JEP-547", "Integrated",
                                "Lazy Constants (Fourth Preview)", "https://openjdk.org/jeps/547"),
                        org.assertj.core.groups.Tuple.tuple("JEP-548", "Proposed to Target",
                                "Vector API (Thirteenth Incubator)", "https://openjdk.org/jeps/548"));
    }

    /**
     * Given a JEP that closes in the window, when the closing carries the resolution "Delivered",
     * then the delivery is reported: in JBS "Delivered" is a resolution of the Closed status.
     */
    @Test
    void reportsDeliveryFromTheResolutionOfAClosedJep() throws Exception {
        String body = search(issue("532", "JEP 532: Primitive Types in Patterns (Fifth Preview)",
                history(12, status("Completed", "Closed"), resolution("Delivered"))));

        List<JepUpdate> updates = adapterServing(body).fetchJepUpdates();

        assertThat(updates).extracting(JepUpdate::jepId, JepUpdate::status)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("JEP-532", "Delivered"));
    }

    @Test
    void searchesJbsForJepsUpdatedInsideTheWindowWithTheirChangelog() throws Exception {
        adapterServing(search()).fetchJepUpdates();

        assertThat(requested).hasSize(1);
        URI uri = requested.getFirst();
        assertThat(uri.getHost()).isEqualTo("bugs.openjdk.org");
        assertThat(uri.getPath()).isEqualTo("/rest/api/2/search");
        assertThat(uri.getQuery())
                .contains("jql=issuetype = JEP AND updated >= -10d")
                .contains("expand=changelog");
    }

    @Test
    void returnsEmptyListForMalformedJson() throws Exception {
        assertThat(adapterServing("NOT JSON").fetchJepUpdates()).isEmpty();
    }

    private OpenJdkJepAdapter adapterServing(String body) throws ReflectiveOperationException {
        OpenJdkJepAdapter adapter = new OpenJdkJepAdapter(PROPS, new ObjectMapper());
        adapter.init();
        Field restClient = OpenJdkJepAdapter.class.getDeclaredField("restClient");
        restClient.setAccessible(true);
        RestClient production = (RestClient) restClient.get(adapter);
        restClient.set(adapter, production.mutate()
                .requestInterceptor((request, requestBody, execution) -> {
                    requested.add(request.getURI());
                    MockClientHttpResponse response =
                            new MockClientHttpResponse(body.getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
                    response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                    return response;
                })
                .build());
        return adapter;
    }

    private static String search(String... issues) {
        return "{\"startAt\":0,\"total\":" + issues.length + ",\"issues\":[" + String.join(",", issues) + "]}";
    }

    private static String issue(String jepNumber, String summary, String... histories) {
        String number = jepNumber == null ? "null" : "\"" + jepNumber + "\"";
        return "{\"key\":\"JDK-1\",\"fields\":{\"summary\":\"" + summary + "\",\"customfield_10701\":" + number
                + "},\"changelog\":{\"histories\":[" + String.join(",", histories) + "]}}";
    }

    private static String history(int hoursAgo, String... items) {
        String created = ZonedDateTime.now(ZoneOffset.UTC).minusHours(hoursAgo).format(JIRA_TIME);
        return "{\"created\":\"" + created + "\",\"items\":[" + String.join(",", items) + "]}";
    }

    private static String status(String from, String to) {
        return "{\"field\":\"status\",\"fromString\":\"" + from + "\",\"toString\":\"" + to + "\"}";
    }

    private static String resolution(String to) {
        return "{\"field\":\"resolution\",\"fromString\":null,\"toString\":\"" + to + "\"}";
    }
}
