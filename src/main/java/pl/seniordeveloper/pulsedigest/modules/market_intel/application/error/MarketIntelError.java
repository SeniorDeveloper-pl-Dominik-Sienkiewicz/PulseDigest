package pl.seniordeveloper.pulsedigest.modules.market_intel.application.error;

import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ReportJobStatus;
import pl.seniordeveloper.pulsedigest.shared.error.DomainError;

import java.time.LocalDate;

/** Expected failures at the edition and auxiliary CLI use-case boundaries. */
public sealed interface MarketIntelError extends DomainError
        permits MarketIntelError.PipelineFailed, MarketIntelError.JobVanished,
        MarketIntelError.ReplayEditionMissing, MarketIntelError.PromptReplayInputMissing,
        MarketIntelError.PromptReplayEditionMissing, MarketIntelError.DryRunFailed,
        MarketIntelError.ArchiveEmpty, MarketIntelError.RetrospectiveEmpty {

    default String code() {
        return "MARKET_INTEL_ERROR";
    }

    /**
     * The pipeline ran to a terminal state other than {@code DELIVERED} — a source-wide blackout, a
     * failed synthesis, or an email that could not be sent. {@code detail} carries the job's own
     * error text when it has one.
     */
    record PipelineFailed(String jobId, ReportJobStatus status, String detail) implements MarketIntelError {

        public String message() {
            String base = "Digest run " + jobId + " ended in " + status;
            return detail == null || detail.isBlank() ? base : base + ": " + detail;
        }
    }

    /**
     * The tracker holds no job for an id it was just given. Not reachable through normal flow; kept
     * because the alternative is a silent {@code exit 0} on a run that produced nothing.
     */
    record JobVanished(String jobId) implements MarketIntelError {

        public String message() {
            return "Digest run " + jobId + " left no job in the tracker";
        }
    }

    record ReplayEditionMissing(String jobId) implements MarketIntelError {
        public String message() {
            return "No edition with job id " + jobId + " in the archive";
        }
    }

    record PromptReplayInputMissing(String jobId) implements MarketIntelError {
        public String message() {
            return promptReplayUnavailable(jobId);
        }
    }

    record PromptReplayEditionMissing(String jobId) implements MarketIntelError {
        public String message() {
            return promptReplayUnavailable(jobId);
        }
    }

    private static String promptReplayUnavailable(String jobId) {
        return "Edition " + jobId + " cannot be prompt-replayed: no stored input, or not in the archive."
                + " Editions written before edition_inputs existed have nothing to re-run.";
    }

    record DryRunFailed() implements MarketIntelError {
        public String message() {
            return "Dry run failed to render the sample edition";
        }
    }

    record ArchiveEmpty(int lookbackDays) implements MarketIntelError {
        public String message() {
            return "Nothing to publish — refusing to overwrite the archive with an empty site";
        }
    }

    record RetrospectiveEmpty(LocalDate from, LocalDate to) implements MarketIntelError {
        public String message() {
            return "No stored editions in the retrospective window — nothing to send";
        }
    }
}
