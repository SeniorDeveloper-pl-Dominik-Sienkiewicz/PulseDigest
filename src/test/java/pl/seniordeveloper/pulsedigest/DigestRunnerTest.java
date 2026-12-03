package pl.seniordeveloper.pulsedigest;

import org.junit.jupiter.api.Test;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.command.GenerateMarketReportService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.error.MarketIntelError;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DeliveryKey;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.EmailDeliveryReceipt;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.PredictionScoreboard;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ReportJobStatus;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.Retrospective;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.RetrospectiveService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.EmailDeliveryPort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.SourceDiscoveryService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.RetrospectivePolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.ArchivePublishService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.DryRunService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.ReplayService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.RunSummaryPort;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.metrics.MetricsLogger;
import pl.seniordeveloper.pulsedigest.shared.result.Result;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DigestRunnerTest {

    private final MetricsLogger metricsLogger = mock(MetricsLogger.class);
    private final RetrospectiveService retrospectiveService = mock(RetrospectiveService.class);
    private final EmailDeliveryPort emailPort = mock(EmailDeliveryPort.class);
    private final DigestRunner runner = new DigestRunner(mock(GenerateMarketReportService.class),
            mock(RunSummaryPort.class),
            mock(ReplayService.class),
            metricsLogger,
            retrospectiveService,
            emailPort,
            mock(SourceDiscoveryService.class),
            new RetrospectivePolicy(90, 30),
            mock(DryRunService.class),
            mock(ArchivePublishService.class));

    /**
     * N43. The snapshot every cost and summary figure is read from must be written while logging is
     * unquestionably alive, not from a JVM shutdown hook racing the logging system's own. Asserting
     * it here is what makes that guarantee hold: the exit-code mapping is the last thing the runner
     * does before {@code System.exit}, so a dump that happens here happens.
     */
    @Test
    void dumpsTheMetricsSnapshotBeforeExitingRatherThanFromAShutdownHook() {
        runner.exitCode(Result.success("j0"));

        verify(metricsLogger).dump();
    }

    @Test
    void aDeliveredRunExitsZero() {
        assertThat(runner.exitCode(Result.success("j1"))).isZero();
    }

    @Test
    void anEmailFailureExitsOne() {
        assertThat(runner.exitCode(failed("j2", ReportJobStatus.EMAIL_FAILED, "resend unavailable"))).isEqualTo(1);
    }

    @Test
    void anErroredRunExitsOne() {
        assertThat(runner.exitCode(failed("j3", ReportJobStatus.ERROR, "boom"))).isEqualTo(1);
    }

    /**
     * A run that never reached a terminal state is a failure, not a success. Exit {@code 0} here
     * would tell GitHub Actions the digest went out when it did not, and the workflow's failure
     * alert hangs off exactly this code.
     */
    @Test
    void aRunLeftInANonTerminalStateExitsOne() {
        assertThat(runner.exitCode(failed("j4", ReportJobStatus.IN_PROGRESS, null))).isEqualTo(1);
    }

    @Test
    void aVanishedJobExitsOne() {
        assertThat(runner.exitCode(Result.failure(new MarketIntelError.JobVanished("j5")))).isEqualTo(1);
    }

    @Test
    void theRetrospectiveIsSentWithTheKeyOfItsWindow() {
        LocalDate from = LocalDate.parse("2026-09-04");
        LocalDate to = LocalDate.parse("2026-12-03");
        Retrospective retrospective = new Retrospective(from, to, 26,
                new PredictionScoreboard(List.of(), 90, 30), List.of(), List.of(), List.of());
        when(retrospectiveService.assemble(any())).thenReturn(retrospective);
        when(emailPort.sendRetrospective(any(), any())).thenReturn(new EmailDeliveryReceipt("resend", "{}"));

        assertThat(runner.retrospective()).isZero();

        verify(emailPort).sendRetrospective(eq(retrospective), eq(DeliveryKey.retrospective(from, to)));
    }

    private static Result<String, MarketIntelError> failed(String jobId, ReportJobStatus status, String detail) {
        return Result.failure(new MarketIntelError.PipelineFailed(jobId, status, detail));
    }
}
