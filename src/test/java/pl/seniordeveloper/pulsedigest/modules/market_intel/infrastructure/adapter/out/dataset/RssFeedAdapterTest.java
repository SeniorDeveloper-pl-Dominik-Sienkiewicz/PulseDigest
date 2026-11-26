package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.dataset;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.RssItem;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.RssProperties;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RssFeedAdapterTest {

    private static final String FEED_URL = "https://feeds.example.test/rss";
    private static final String TITLE = "Generally available: Container Apps — Poland Central";

    /**
     * Given a feed served as UTF-8 with a byte-order mark and a Content-Type without a charset (the
     * shape of the Azure updates feed), when the adapter reads it, then the item comes through with
     * its title intact. Decoded as text first, the response becomes ISO-8859-1 by HTTP default: the
     * mark turns into characters before the XML declaration and the parser rejects the whole feed.
     */
    @Test
    void fetchAllReadsAUtf8FeedThatStartsWithAByteOrderMark() throws Exception {
        String pubDate = ZonedDateTime.now(ZoneOffset.UTC).minusHours(1)
                .format(DateTimeFormatter.RFC_1123_DATE_TIME);
        String xml = "﻿<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                + "<rss version=\"2.0\"><channel><title>Updates</title>"
                + "<item><title>" + TITLE + "</title>"
                + "<link>https://updates.example.test/1</link>"
                + "<description>Now in a new region.</description>"
                + "<pubDate>" + pubDate + "</pubDate></item>"
                + "</channel></rss>";
        byte[] body = xml.getBytes(StandardCharsets.UTF_8);

        RssFeedAdapter adapter = adapterServing(body, new String(body, StandardCharsets.ISO_8859_1));

        List<RssItem> items = adapter.fetchAll();

        assertThat(items).extracting(RssItem::title).containsExactly(TITLE);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static RssFeedAdapter adapterServing(byte[] bytes, String textAsHttpDecodesIt) throws Exception {
        RssProperties props = new RssProperties(
                10, List.of(new RssProperties.FeedConfig("Updates", FEED_URL)), 104);
        RssFeedAdapter adapter = new RssFeedAdapter(props);

        RestClient restClient = mock(RestClient.class);
        RestClient.RequestHeadersUriSpec uriSpec = mock(RestClient.RequestHeadersUriSpec.class);
        RestClient.ResponseSpec responseSpec = mock(RestClient.ResponseSpec.class);
        when(restClient.get()).thenReturn(uriSpec);
        when(uriSpec.uri(anyString(), any(Object[].class))).thenReturn(uriSpec);
        when(uriSpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.body(byte[].class)).thenReturn(bytes);
        when(responseSpec.body(String.class)).thenReturn(textAsHttpDecodesIt);

        Field restClientField = RssFeedAdapter.class.getDeclaredField("restClient");
        restClientField.setAccessible(true);
        restClientField.set(adapter, restClient);
        return adapter;
    }
}
