package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.dataset;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.client.RestClient;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.RedditProperties;

import java.lang.reflect.Field;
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
                new ObjectMapper(), new RedditProperties(List.of("java"), 15, 30));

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
}
