package pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy;

/** Narrow application-layer policy for shortlist deep fetching. */
public record ArticleFetchPolicy(
        boolean enabled,
        int maxItems,
        int maxChars,
        int minChars,
        int timeoutSeconds
) {
}
