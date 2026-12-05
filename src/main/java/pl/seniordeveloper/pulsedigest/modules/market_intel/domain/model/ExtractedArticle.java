package pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model;

import java.time.Instant;

/** Readable article text and publication metadata fetched for a shortlisted item. */
public record ExtractedArticle(
        String canonicalUrl,
        String plainText,
        Instant publishedAt,
        int httpStatus,
        String extractor
) {
}
