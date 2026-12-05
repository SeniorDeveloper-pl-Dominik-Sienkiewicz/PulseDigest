package pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * A regulatory deadline relevant to the reader's engineering and compliance roadmap.
 *
 * <p>Like end-of-life dates, statutory enforcement dates do not depend on news cycles — a date
 * simply arrives. Keeping {@code validAsOf} on every entry ensures the digest never presents a
 * stale compliance table as current fact.
 *
 * @param name       milestone name, e.g. {@code EU AI Act — Art. 50 transparency}
 * @param date       effective or enforcement date
 * @param regulation regulation identifier, e.g. {@code AI Act (EU 2024/1689)}
 * @param impact     short engineering/compliance impact note
 * @param validAsOf  date when this entry was last verified against official sources
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RegulatoryDeadline(
        String name,
        LocalDate date,
        String regulation,
        String impact,
        LocalDate validAsOf
) {

    /** Already effective or past as of {@code today}. */
    @JsonIgnore
    public boolean isPast(LocalDate today) {
        return date.isBefore(today);
    }

    /** Already past, but within {@code recentPastDays} of {@code today}. */
    @JsonIgnore
    public boolean isRecentlyPast(LocalDate today, int recentPastDays) {
        return isPast(today) && !date.isBefore(today.minusDays(recentPastDays));
    }

    /** Upcoming (or today) within {@code months} months of {@code today}. */
    @JsonIgnore
    public boolean isDueWithin(LocalDate today, int months) {
        return !isPast(today) && !date.isAfter(today.plusMonths(months));
    }

    /** Whole months from {@code today} until {@code date}; negative once past. */
    @JsonIgnore
    public long monthsUntil(LocalDate today) {
        return ChronoUnit.MONTHS.between(today, date);
    }

    /** Whole days elapsed since {@code date}; zero or negative if not yet past. */
    @JsonIgnore
    public long daysPast(LocalDate today) {
        return ChronoUnit.DAYS.between(date, today);
    }
}
