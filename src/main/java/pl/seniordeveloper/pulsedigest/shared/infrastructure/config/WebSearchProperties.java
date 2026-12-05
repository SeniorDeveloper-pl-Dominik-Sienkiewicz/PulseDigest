package pl.seniordeveloper.pulsedigest.shared.infrastructure.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * Settings for hybrid web search ({@code Tavily} and {@code Gemini Google Search Grounding}).
 */
@ConfigurationProperties(prefix = "report.web-search")
@Validated
public record WebSearchProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("7") @Min(1) int lookbackDays,
        @DefaultValue("5") @Min(1) int maxResultsPerQuery,
        @DefaultValue @NotNull @Valid Tavily tavily,
        @DefaultValue @NotNull @Valid Gemini gemini,
        @DefaultValue List<@Valid QuerySpec> queries
) {

    public WebSearchProperties {
        tavily = tavily != null ? tavily : new Tavily("https://api.tavily.com", "");
        gemini = gemini != null ? gemini : new Gemini("https://generativelanguage.googleapis.com", "", "gemini-2.5-flash");
        queries = queries != null ? List.copyOf(queries) : List.of();
    }

    public record Tavily(
            @DefaultValue("https://api.tavily.com") @NotBlank String baseUrl,
            @DefaultValue("") String apiKey
    ) {
        public Tavily {
            baseUrl = baseUrl != null ? baseUrl.strip() : "https://api.tavily.com";
            apiKey = apiKey != null ? apiKey.strip() : "";
        }

        public boolean isConfigured() {
            return !apiKey.isBlank();
        }
    }

    public record Gemini(
            @DefaultValue("https://generativelanguage.googleapis.com") @NotBlank String baseUrl,
            @DefaultValue("") String apiKey,
            @DefaultValue("gemini-2.5-flash") @NotBlank String model
    ) {
        public Gemini {
            baseUrl = baseUrl != null ? baseUrl.strip() : "https://generativelanguage.googleapis.com";
            apiKey = apiKey != null ? apiKey.strip() : "";
            model = model != null ? model.strip() : "gemini-2.5-flash";
        }

        public boolean isConfigured() {
            return !apiKey.isBlank();
        }
    }

    public record QuerySpec(
            @NotBlank String label,
            @NotBlank String pool,
            @NotBlank String query
    ) {
    }
}
