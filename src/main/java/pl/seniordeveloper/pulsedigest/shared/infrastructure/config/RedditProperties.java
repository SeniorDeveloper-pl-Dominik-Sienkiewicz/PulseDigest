package pl.seniordeveloper.pulsedigest.shared.infrastructure.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.util.List;

@ConfigurationProperties(prefix = "report.reddit")
@Validated
public record RedditProperties(
        @NotEmpty List<@NotBlank String> subreddits,
        @Min(1) int limit,
        @Min(0) int minScore,
        @DefaultValue("") String clientId,
        @DefaultValue("") String clientSecret
) {

    /** Both halves of a Reddit "script" app's credentials are set, so the app-only OAuth flow applies. */
    public boolean hasCredentials() {
        return !clientId.isBlank() && !clientSecret.isBlank();
    }
}
