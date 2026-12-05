package pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.time.Instant;

/** Readable article text and publication metadata fetched for a shortlisted item. */
public record ExtractedArticle(
        String canonicalUrl,
        String plainText,
        Instant publishedAt,
        int httpStatus,
        String extractor
) {

    /** Returns {@code true} when the origin confirmed the URL is dead (404 or 410). */
    @JsonIgnore
    public boolean isDeadLink() {
        return httpStatus == 404 || httpStatus == 410;
    }

    /** Returns {@code true} when readable article text was extracted. */
    public boolean hasContent() {
        return plainText != null && !plainText.isBlank();
    }
}
