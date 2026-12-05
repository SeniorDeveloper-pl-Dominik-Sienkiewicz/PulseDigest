package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.content;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ExtractedArticle;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.ArticleFetchProperties;

import java.time.Instant;
import java.util.Optional;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

class ArticleContentAdapterIT {

    private WireMockServer articleServer;
    private WireMockServer firecrawlServer;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        articleServer = new WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort());
        firecrawlServer = new WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort());
        articleServer.start();
        firecrawlServer.start();
    }

    @AfterEach
    void tearDown() {
        if (articleServer != null) {
            articleServer.stop();
        }
        if (firecrawlServer != null) {
            firecrawlServer.stop();
        }
    }

    @Test
    void returnsHttpExtractedArticleWithoutCallingFirecrawlOnHttp200() {
        String html = """
                <html>
                <head><meta property="article:published_time" content="2026-12-02T10:15:30Z"/></head>
                <body><article><p>%s</p></article></body>
                </html>
                """.formatted("Detailed benchmark with 42000 req/s on Java 27. ".repeat(8));

        articleServer.stubFor(get(urlPathEqualTo("/article"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "text/html; charset=utf-8")
                        .withBody(html)));

        ArticleContentAdapter adapter = new ArticleContentAdapter(
                propertiesWithFirecrawl(10), objectMapper);

        Optional<ExtractedArticle> result = adapter.fetch("http://localhost:" + articleServer.port() + "/article");

        assertThat(result).isPresent();
        assertThat(result.get().extractor()).isEqualTo("http");
        assertThat(result.get().httpStatus()).isEqualTo(200);
        assertThat(result.get().publishedAt()).isEqualTo(Instant.parse("2026-12-02T10:15:30Z"));
        assertThat(result.get().plainText()).contains("42000 req/s");
        firecrawlServer.verify(0, postRequestedFor(urlPathEqualTo("/v1/scrape")));
    }

    @Test
    void fallsBackToFirecrawlWhenHttpReturns403AndFirecrawlIsConfigured() {
        articleServer.stubFor(get(urlPathEqualTo("/blocked"))
                .willReturn(aResponse().withStatus(403)));
        firecrawlServer.stubFor(post(urlPathEqualTo("/v1/scrape"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "success": true,
                                  "data": {
                                    "markdown": "%s",
                                    "metadata": {
                                      "publishedTime": "2026-12-03T07:00:00Z",
                                      "statusCode": 200
                                    }
                                  }
                                }
                                """.formatted("Cloudflare bypassed content with real metrics n=1126. ".repeat(6)))));

        ArticleContentAdapter adapter = new ArticleContentAdapter(
                propertiesWithFirecrawl(10), objectMapper);

        Optional<ExtractedArticle> result = adapter.fetch("http://localhost:" + articleServer.port() + "/blocked");

        assertThat(result).isPresent();
        assertThat(result.get().extractor()).isEqualTo("firecrawl");
        assertThat(result.get().publishedAt()).isEqualTo(Instant.parse("2026-12-03T07:00:00Z"));
        assertThat(result.get().plainText()).contains("n=1126");
        firecrawlServer.verify(1, postRequestedFor(urlPathEqualTo("/v1/scrape"))
                .withHeader("Authorization", equalTo("Bearer fc-test-key"))
                .withRequestBody(containing("\"onlyMainContent\":true")));
    }

    @Test
    void fallsBackToFirecrawlWhenHttpReturnsEmptySpaShell() {
        articleServer.stubFor(get(urlPathEqualTo("/spa"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "text/html")
                        .withBody("<html><body><div id=\"app\"></div></body></html>")));
        firecrawlServer.stubFor(post(urlPathEqualTo("/v1/scrape"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "success": true,
                                  "data": {
                                    "markdown": "%s"
                                  }
                                }
                                """.formatted("Rendered SPA article body with detailed numbers. ".repeat(6)))));

        ArticleContentAdapter adapter = new ArticleContentAdapter(
                propertiesWithFirecrawl(10), objectMapper);

        Optional<ExtractedArticle> result = adapter.fetch("http://localhost:" + articleServer.port() + "/spa");

        assertThat(result).isPresent();
        assertThat(result.get().extractor()).isEqualTo("firecrawl");
    }

    @Test
    void returnsEmptyOn403WhenFirecrawlIsNotConfigured() {
        articleServer.stubFor(get(urlPathEqualTo("/blocked"))
                .willReturn(aResponse().withStatus(403)));

        ArticleContentAdapter adapter = new ArticleContentAdapter(
                propertiesWithoutFirecrawl(10), objectMapper);

        Optional<ExtractedArticle> result = adapter.fetch("http://localhost:" + articleServer.port() + "/blocked");

        assertThat(result).isEmpty();
        firecrawlServer.verify(0, postRequestedFor(urlPathEqualTo("/v1/scrape")));
    }

    @Test
    void returnsDeadLinkMetadataOnHttp404And410WithoutCallingFirecrawl() {
        articleServer.stubFor(get(urlPathEqualTo("/missing"))
                .willReturn(aResponse().withStatus(404)));
        articleServer.stubFor(get(urlPathEqualTo("/gone"))
                .willReturn(aResponse().withStatus(410)));

        ArticleContentAdapter adapter = new ArticleContentAdapter(
                propertiesWithFirecrawl(10), objectMapper);

        Optional<ExtractedArticle> notFound = adapter.fetch("http://localhost:" + articleServer.port() + "/missing");
        Optional<ExtractedArticle> gone = adapter.fetch("http://localhost:" + articleServer.port() + "/gone");

        assertThat(notFound).isPresent();
        assertThat(notFound.get().httpStatus()).isEqualTo(404);
        assertThat(notFound.get().plainText()).isEmpty();
        assertThat(gone).isPresent();
        assertThat(gone.get().httpStatus()).isEqualTo(410);
        assertThat(gone.get().plainText()).isEmpty();
        firecrawlServer.verify(0, postRequestedFor(urlPathEqualTo("/v1/scrape")));
    }

    @Test
    void returnsEmptyGracefullyWhenHttpTimesOut() {
        articleServer.stubFor(get(urlPathEqualTo("/slow"))
                .willReturn(aResponse()
                        .withFixedDelay(2500)
                        .withStatus(200)
                        .withBody("<html><body><article>Too late</article></body></html>")));

        ArticleContentAdapter adapter = new ArticleContentAdapter(
                propertiesWithoutFirecrawl(1), objectMapper);

        Optional<ExtractedArticle> result = adapter.fetch("http://localhost:" + articleServer.port() + "/slow");

        assertThat(result).isEmpty();
    }

    private ArticleFetchProperties propertiesWithFirecrawl(int timeoutSeconds) {
        return new ArticleFetchProperties(
                true, 15, 3000, 200, timeoutSeconds,
                new ArticleFetchProperties.Firecrawl("http://localhost:" + firecrawlServer.port(), "fc-test-key"));
    }

    private ArticleFetchProperties propertiesWithoutFirecrawl(int timeoutSeconds) {
        return new ArticleFetchProperties(
                true, 15, 3000, 200, timeoutSeconds,
                new ArticleFetchProperties.Firecrawl("", ""));
    }
}
