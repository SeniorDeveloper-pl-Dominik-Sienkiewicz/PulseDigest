package pl.seniordeveloper.pulsedigest.shared.infrastructure.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.List;

@ConfigurationProperties(prefix = "report.hugging-face")
@Validated
public record HuggingFaceProperties(
        @NotBlank String baseUrl,
        @Min(1) int limit,
        @Min(0) long minLikes,
        @Min(0) long minDownloads,
        @NotEmpty List<@NotBlank String> relevantPipelines,
        List<@NotBlank String> excludedNameMarkers
) {

    /**
     * @param excludedNameMarkers case-insensitive fragments of a model name that mark a community
     *                            re-upload of someone else's model (a quantization, a format
     *                            conversion, a safety-stripped copy) rather than a new model
     */
    public HuggingFaceProperties {
        excludedNameMarkers = excludedNameMarkers != null ? List.copyOf(excludedNameMarkers) : List.of();
    }
}
