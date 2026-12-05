package pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model;

import java.time.Instant;

/**
 * Result hit from hybrid web search (Tavily or Gemini Google Search Grounding).
 */
public record WebSearchHit(
        String title,
        String url,
        String queryLabel,
        String pool,
        String snippet,
        Instant publishedAt,
        String provider
) {
}
