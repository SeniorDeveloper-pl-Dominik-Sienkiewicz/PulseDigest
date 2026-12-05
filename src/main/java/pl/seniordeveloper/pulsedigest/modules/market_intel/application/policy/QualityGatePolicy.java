package pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy;

/**
 * Configuration policy for the deterministic post-synthesis {@code EditionQualityGateService}.
 */
public record QualityGatePolicy(int webSearchLookbackDays) {

    public QualityGatePolicy {
        if (webSearchLookbackDays <= 0) {
            webSearchLookbackDays = 7;
        }
    }
}
