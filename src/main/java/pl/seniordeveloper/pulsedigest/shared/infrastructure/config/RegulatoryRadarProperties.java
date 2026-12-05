package pl.seniordeveloper.pulsedigest.shared.infrastructure.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.LocalDate;
import java.util.List;

/**
 * Curated regulatory enforcement deadlines table.
 *
 * <p>Kept deterministic in configuration so statutory dates (AI Act, CRA, KSeF, DORA, NIS2) are
 * never missed due to quiet news weeks or LLM hallucinations. {@code validAsOf} is mandatory and
 * surfaced in the digest so stale tables are visible to the reader.
 *
 * @param enabled          whether the regulatory radar section is evaluated
 * @param warnWithinMonths lookahead window in months for upcoming deadlines
 * @param validAsOf        date when the entries below were last verified against official sources
 * @param entries          curated list of regulatory milestones
 */
@ConfigurationProperties(prefix = "report.regulatory-radar")
@Validated
public record RegulatoryRadarProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("6") @Min(1) int warnWithinMonths,
        @NotNull LocalDate validAsOf,
        @Valid @DefaultValue List<Entry> entries
) {

    public RegulatoryRadarProperties {
        entries = entries != null ? List.copyOf(entries) : List.of();
    }

    public record Entry(
            @NotBlank String name,
            @NotNull LocalDate date,
            @NotBlank String regulation,
            @NotBlank String impact
    ) {
    }
}
