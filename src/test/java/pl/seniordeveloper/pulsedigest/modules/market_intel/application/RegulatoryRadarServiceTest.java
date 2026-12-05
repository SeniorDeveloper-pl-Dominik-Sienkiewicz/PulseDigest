package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import org.junit.jupiter.api.Test;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.RegulatoryRadarPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.RegulatoryDeadline;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RegulatoryRadarServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);
    private static final LocalDate CHECKED = LocalDate.of(2026, 12, 5);

    @Test
    void reportsRecentlyPassedDeadlinesWithinThirtyDays() {
        var radar = radar(6, deadline("AI Act — Art. 50", 2026, 12, 2));

        assertThat(radar.due(TODAY)).extracting(RegulatoryDeadline::name)
                .containsExactly("AI Act — Art. 50");
    }

    @Test
    void ignoresDeadlinesOlderThanThirtyDays() {
        var radar = radar(6, deadline("Old milestone", 2026, 10, 1));

        assertThat(radar.due(TODAY)).isEmpty();
    }

    @Test
    void reportsUpcomingDeadlinesWithinWarningWindow() {
        var radar = radar(6, deadline("KSeF mikrofirmy", 2027, 1, 1));

        assertThat(radar.due(TODAY)).extracting(RegulatoryDeadline::name)
                .containsExactly("KSeF mikrofirmy");
    }

    @Test
    void staysSilentAboutDeadlinesBeyondWarningWindow() {
        var radar = radar(6, deadline("AI Act Annex III", 2027, 12, 2));

        assertThat(radar.due(TODAY)).isEmpty();
    }

    @Test
    void sortsMatchingDeadlinesChronologically() {
        var radar = radar(6,
                deadline("Later", 2027, 3, 1),
                deadline("Past", 2026, 12, 2),
                deadline("Soon", 2027, 1, 1));

        assertThat(radar.due(TODAY)).extracting(RegulatoryDeadline::name)
                .containsExactly("Past", "Soon", "Later");
    }

    @Test
    void returnsEmptyWhenDisabled() {
        var radar = new RegulatoryRadarService(new RegulatoryRadarPolicy(
                false, 6, CHECKED, List.of(deadline("KSeF", 2027, 1, 1))));

        assertThat(radar.due(TODAY)).isEmpty();
    }

    @Test
    void flagsTableAsStaleAfter180Days() {
        var fresh = new RegulatoryRadarService(new RegulatoryRadarPolicy(
                true, 6, TODAY.minusDays(180), List.of()));
        var stale = new RegulatoryRadarService(new RegulatoryRadarPolicy(
                true, 6, TODAY.minusDays(181), List.of()));

        assertThat(fresh.isTableStale(TODAY)).isFalse();
        assertThat(stale.isTableStale(TODAY)).isTrue();
    }

    private static RegulatoryRadarService radar(int warnWithinMonths, RegulatoryDeadline... entries) {
        return new RegulatoryRadarService(
                new RegulatoryRadarPolicy(true, warnWithinMonths, CHECKED, List.of(entries)));
    }

    private static RegulatoryDeadline deadline(String name, int year, int month, int day) {
        return new RegulatoryDeadline(name, LocalDate.of(year, month, day),
                "EU 2024/1689", "Mandatory compliance milestone", CHECKED);
    }
}
