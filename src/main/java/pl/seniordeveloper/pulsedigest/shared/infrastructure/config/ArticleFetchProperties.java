package pl.seniordeveloper.pulsedigest.shared.infrastructure.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Settings for shortlist deep fetching ({@code ArticleContentPort}).
 *
 * <p>Controls how many shortlisted items are fetched in full, the character limits for extracted
 * content, the per-article timeout, and the optional Firecrawl fallback for Cloudflare/SPA pages.
 */
@ConfigurationProperties(prefix = "report.article-fetch")
@Validated
public record ArticleFetchProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("15") @Min(1) int maxItems,
        @DefaultValue("3000") @Min(100) int maxChars,
        @DefaultValue("200") @Min(1) int minChars,
        @DefaultValue("10") @Min(1) int timeoutSeconds,
        @DefaultValue @NotNull @Valid Firecrawl firecrawl
) {

    public ArticleFetchProperties {
        firecrawl = firecrawl != null ? firecrawl : new Firecrawl("", "");
    }

    /** Optional Firecrawl scrape endpoint used only when plain HTTP hits 403/429 or empty SPA HTML. */
    public record Firecrawl(
            @DefaultValue("") String baseUrl,
            @DefaultValue("") String apiKey
    ) {

        public Firecrawl {
            baseUrl = baseUrl != null ? baseUrl.strip() : "";
            apiKey = apiKey != null ? apiKey.strip() : "";
        }

        public boolean isConfigured() {
            return !baseUrl.isBlank();
        }
    }
}
