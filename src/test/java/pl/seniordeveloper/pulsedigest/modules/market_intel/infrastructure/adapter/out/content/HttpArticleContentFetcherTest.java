package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.content;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class HttpArticleContentFetcherTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private HttpArticleContentFetcher fetcher(int maxChars, int minChars) {
        return new HttpArticleContentFetcher(RestClient.builder().build(), objectMapper, maxChars, minChars);
    }

    @Test
    void extractsReadableTextFromArticleAndStripsNavigationAndScripts() {
        String html = """
                <html>
                <head><title>Ignored Title</title><style>.hidden { display: none; }</style></head>
                <body>
                  <header>Site Header</header>
                  <nav>Home | Docs | Pricing</nav>
                  <article>
                    <h1>Java 27 Virtual Threads</h1>
                    <p>Benchmark measured 120000 requests/sec with 16 cores in production.</p>
                    <script>window.alert('xss');</script>
                  </article>
                  <aside>Related links</aside>
                  <footer>Copyright 2026</footer>
                </body>
                </html>
                """;

        var outcome = fetcher(3000, 20).extractFromHtml("https://example.com/post?utm_source=hn", html, 200);

        assertThat(outcome.fallbackEligible()).isFalse();
        assertThat(outcome.httpStatus()).isEqualTo(200);
        assertThat(outcome.article()).isNotNull();
        assertThat(outcome.article().canonicalUrl()).isEqualTo("https://example.com/post");
        assertThat(outcome.article().extractor()).isEqualTo("http");
        assertThat(outcome.article().plainText())
                .contains("Java 27 Virtual Threads")
                .contains("120000 requests/sec")
                .doesNotContain("Home | Docs")
                .doesNotContain("Site Header")
                .doesNotContain("Copyright 2026")
                .doesNotContain("Related links")
                .doesNotContain("window.alert")
                .doesNotContain(".hidden");
    }

    @Test
    void fallsBackToMainThenBodyWhenArticleTagIsAbsent() {
        String mainHtml = "<html><body><nav>Nav</nav><main><p>Main content with enough characters.</p></main></body></html>";
        String bodyHtml = "<html><body><nav>Nav</nav><div><p>Body content with enough characters.</p></div></body></html>";

        var mainOutcome = fetcher(3000, 10).extractFromHtml("https://example.com/main", mainHtml, 200);
        var bodyOutcome = fetcher(3000, 10).extractFromHtml("https://example.com/body", bodyHtml, 200);

        assertThat(mainOutcome.article()).isNotNull();
        assertThat(mainOutcome.article().plainText()).isEqualTo("Main content with enough characters.");
        assertThat(bodyOutcome.article()).isNotNull();
        assertThat(bodyOutcome.article().plainText()).isEqualTo("Body content with enough characters.");
    }

    @Test
    void truncatesExtractedTextToMaxChars() {
        String longText = "A".repeat(500);
        String html = "<html><body><article><p>" + longText + "</p></article></body></html>";

        var outcome = fetcher(150, 20).extractFromHtml("https://example.com/long", html, 200);

        assertThat(outcome.article()).isNotNull();
        assertThat(outcome.article().plainText()).hasSize(150);
    }

    @Test
    void marksShortOrEmptySpaHtmlAsFallbackEligible() {
        String spaHtml = "<html><body><div id=\"root\">Loading...</div></body></html>";

        var outcome = fetcher(3000, 200).extractFromHtml("https://example.com/spa", spaHtml, 200);

        assertThat(outcome.article()).isNull();
        assertThat(outcome.fallbackEligible()).isTrue();
        assertThat(outcome.httpStatus()).isEqualTo(200);
    }

    @Test
    void parsesPublishedAtFromJsonLdGraphBeforeStrippingScripts() {
        String html = """
                <html>
                <head>
                  <script type="application/ld+json">
                  {
                    "@context": "https://schema.org",
                    "@graph": [
                      {"@type": "WebSite", "name": "Example"},
                      {"@type": "TechArticle", "datePublished": "2026-12-01T08:30:00Z"}
                    ]
                  }
                  </script>
                  <meta property="article:published_time" content="2020-01-01T00:00:00Z"/>
                </head>
                <body><article><p>Enough article content to pass minimum threshold.</p></article></body>
                </html>
                """;

        var outcome = fetcher(3000, 20).extractFromHtml("https://example.com/jsonld", html, 200);

        assertThat(outcome.article()).isNotNull();
        assertThat(outcome.article().publishedAt()).isEqualTo(Instant.parse("2026-12-01T08:30:00Z"));
    }

    @Test
    void parsesPublishedAtFromMetaAndTimeFallbackTags() {
        String metaHtml = """
                <html>
                <head><meta property="article:published_time" content="2026-11-15T14:00:00+02:00"/></head>
                <body><article><p>Article body with enough characters for threshold.</p></article></body>
                </html>
                """;
        String timeHtml = """
                <html>
                <body>
                  <article>
                    <time datetime="2026-10-20">Oct 20, 2026</time>
                    <p>Article body with enough characters for threshold.</p>
                  </article>
                </body>
                </html>
                """;

        var metaOutcome = fetcher(3000, 20).extractFromHtml("https://example.com/meta", metaHtml, 200);
        var timeOutcome = fetcher(3000, 20).extractFromHtml("https://example.com/time", timeHtml, 200);

        assertThat(metaOutcome.article().publishedAt()).isEqualTo(Instant.parse("2026-11-15T12:00:00Z"));
        assertThat(timeOutcome.article().publishedAt()).isEqualTo(Instant.parse("2026-10-20T00:00:00Z"));
    }
}
