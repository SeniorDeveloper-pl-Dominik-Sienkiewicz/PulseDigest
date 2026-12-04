package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.dataset;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.web.client.RestClient;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.RedditProperties;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RedditSearchAdapterTest {

    /**
     * Given runs 72–96 hours apart, when the adapter asks for a subreddit's top posts, then it asks
     * for the week's. Reddit's next window down is a single day, which would drop most of the time
     * since the previous edition.
     */
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void fetchTopPostsCoversTheWholeGapBetweenEditions() throws Exception {
        RedditSearchAdapter adapter = new RedditSearchAdapter(
                new ObjectMapper(), new RedditProperties(List.of("java"), 15, 30, "", ""));

        ArgumentCaptor<String> uriTemplate = ArgumentCaptor.forClass(String.class);
        RestClient restClient = mock(RestClient.class);
        RestClient.RequestHeadersUriSpec uriSpec = mock(RestClient.RequestHeadersUriSpec.class);
        RestClient.ResponseSpec responseSpec = mock(RestClient.ResponseSpec.class);
        when(restClient.get()).thenReturn(uriSpec);
        when(uriSpec.uri(uriTemplate.capture(), any(Object[].class))).thenReturn(uriSpec);
        when(uriSpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.body(String.class)).thenReturn("{\"data\":{\"children\":[]}}");
        Field restClientField = RedditSearchAdapter.class.getDeclaredField("restClient");
        restClientField.setAccessible(true);
        restClientField.set(adapter, restClient);

        adapter.fetchTopPosts();

        assertThat(uriTemplate.getValue()).contains("t=week").doesNotContain("t=day");
    }

    /**
     * Given a Reddit "script" app's credentials, when the adapter fetches, then it signs in with the
     * app-only OAuth flow once and reads every subreddit from oauth.reddit.com with the bearer token:
     * Reddit answers anonymous .json requests from hosted runners with 403.
     */
    @Test
    void withCredentialsSignsInOnceAndReadsThroughTheOauthHost() throws Exception {
        List<String> sent = new ArrayList<>();
        RedditSearchAdapter adapter = adapterRecording(
                new RedditProperties(List.of("java", "kubernetes"), 15, 30, "app-id", "app-secret"), sent);

        adapter.fetchTopPosts();

        String basic = "Basic " + Base64.getEncoder()
                .encodeToString("app-id:app-secret".getBytes(StandardCharsets.UTF_8));
        assertThat(sent).containsExactly(
                "POST https://www.reddit.com/api/v1/access_token " + basic + " grant_type=client_credentials",
                "GET https://oauth.reddit.com/r/java/top?t=week&limit=15 Bearer token-1 ",
                "GET https://oauth.reddit.com/r/kubernetes/top?t=week&limit=15 Bearer token-1 ");
    }

    @Test
    void withoutCredentialsReadsAnonymously() throws Exception {
        List<String> sent = new ArrayList<>();
        RedditSearchAdapter adapter = adapterRecording(new RedditProperties(List.of("java"), 15, 30, "", ""), sent);

        adapter.fetchTopPosts();

        assertThat(sent).containsExactly("GET https://www.reddit.com/r/java/top.json?t=week&limit=15 null ");
    }

    private static RedditSearchAdapter adapterRecording(RedditProperties props, List<String> sent)
            throws ReflectiveOperationException {
        RedditSearchAdapter adapter = new RedditSearchAdapter(new ObjectMapper(), props);
        adapter.init();
        Field restClient = RedditSearchAdapter.class.getDeclaredField("restClient");
        restClient.setAccessible(true);
        RestClient production = (RestClient) restClient.get(adapter);
        restClient.set(adapter, production.mutate()
                .requestInterceptor((request, body, execution) -> {
                    sent.add(request.getMethod() + " " + request.getURI() + " "
                            + request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION) + " "
                            + new String(body, StandardCharsets.UTF_8));
                    String json = request.getURI().getPath().endsWith("/access_token")
                            ? "{\"access_token\":\"token-1\",\"token_type\":\"bearer\",\"expires_in\":86400}"
                            : "{\"data\":{\"children\":[]}}";
                    MockClientHttpResponse response =
                            new MockClientHttpResponse(json.getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
                    response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                    return response;
                })
                .build());
        return adapter;
    }
}
