package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.RegulatoryRadarPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.RegulatoryDeadline;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;

/**
 * Selects regulatory deadlines due within the configured lookahead window or recently effective.
 *
 * <p>Like {@link EolRadarService}, this is completely deterministic and bypasses LLM scoring and
 * prompt budgets so statutory compliance dates are never silently dropped.
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class RegulatoryRadarService {

    static final int RECENT_PAST_DAYS = 30;

    private final RegulatoryRadarPolicy policy;

    public List<RegulatoryDeadline> due(LocalDate today) {
        if (!policy.enabled() || policy.entries().isEmpty()) {
            return List.of();
        }
        if (isTableStale(today)) {
            long ageDays = policy.validAsOf() != null
                    ? ChronoUnit.DAYS.between(policy.validAsOf(), today)
                    : -1;
            log.warn("regulatory-radar table is stale (valid_as_of={}, age_days={})",
                    policy.validAsOf(), ageDays);
        }
        List<RegulatoryDeadline> due = policy.entries().stream()
                .filter(d -> d.isRecentlyPast(today, RECENT_PAST_DAYS)
                        || d.isDueWithin(today, policy.warnWithinMonths()))
                .sorted(Comparator.comparing(RegulatoryDeadline::date))
                .toList();
        log.info("regulatory-radar known={} due={} table_valid_as_of={} warn_within_months={}",
                policy.entries().size(), due.size(), policy.validAsOf(), policy.warnWithinMonths());
        return due;
    }

    public boolean isTableStale(LocalDate today) {
        return policy.isStale(today);
    }
}
