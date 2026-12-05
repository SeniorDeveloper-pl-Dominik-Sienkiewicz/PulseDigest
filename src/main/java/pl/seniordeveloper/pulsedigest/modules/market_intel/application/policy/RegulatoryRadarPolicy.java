package pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy;

import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.RegulatoryDeadline;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Narrow application policy for the deterministic regulatory deadlines radar.
 *
 * <p>{@code validAsOf} tracks when the curated table was last verified so stale dates are flagged
 * loudly rather than presented with false confidence.
 */
public record RegulatoryRadarPolicy(
        boolean enabled,
        int warnWithinMonths,
        LocalDate validAsOf,
        List<RegulatoryDeadline> entries
) {

    /** Threshold after which the curated table is considered stale and triggers a warning. */
    public static final int STALE_AFTER_DAYS = 180;

    public RegulatoryRadarPolicy {
        entries = entries != null ? List.copyOf(entries) : List.of();
    }

    public boolean isStale(LocalDate today) {
        return validAsOf == null || ChronoUnit.DAYS.between(validAsOf, today) > STALE_AFTER_DAYS;
    }
}
