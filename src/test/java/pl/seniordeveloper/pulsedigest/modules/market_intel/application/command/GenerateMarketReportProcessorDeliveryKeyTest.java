package pl.seniordeveloper.pulsedigest.modules.market_intel.application.command;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.CalibrationService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.EditionDeliveryGuard;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.EditionQualityGateService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.EolRadarService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.MarketIntelJobTracker;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.RegulatoryRadarService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.StackSecurityRadarService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.RegulatoryRadarPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.MarketResearchService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.ReaderProfileService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.ReadingTimeService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.SavedBacklogService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.SelfCritiqueService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.SemanticClusteringService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.SignalScoringService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.SourceYieldService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.StackMatchService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.TrendVelocityService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.WeeklyRecapService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.DeliveryGuardPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.EolPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.FeedbackNudgePolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.QualityGatePolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.ReaderProfilePolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.ReportHistoryPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.SavedBacklogPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.ScoringPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.SelfCritiquePolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.SemanticClusteringPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.SourceFloorPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.CritiqueVerdict;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DeliveryKey;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.EmailDeliveryReceipt;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.HackerNewsPost;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.RawCounts;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ReportData;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ReportJob;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.RssItem;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SoftwareRelease;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SourceFetchReport;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.DependencyProfilePort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.EditionArchivePort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.EditionDeliveryPort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.EditionInputPort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.EmailDeliveryPort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.FeedbackPort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.LlmSynthesisPort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.ReaderProfileDistillerPort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.ReaderProfilePort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.ReportHistoryPort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.ReportStoragePort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.RunSummaryPort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ResearchResult;
import pl.seniordeveloper.pulsedigest.testing.ResearchResults;
import pl.seniordeveloper.pulsedigest.testing.TestModels;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FR-7. Every mail the pipeline sends carries the idempotency key of what it is: the digest is keyed
 * by its edition, a failure alert by its edition and run. The expected edition is read from the date
 * the pipeline handed to the delivery guard, so the test never reads the clock a second time.
 *
 * <p>A class of its own for the same reason as {@link GenerateMarketReportProcessorSourceFloorTest}:
 * {@link GenerateMarketReportProcessorTest} sits near the 500-line ceiling.
 */
class GenerateMarketReportProcessorDeliveryKeyTest {

    private static final int FLOOR = 3;
    private static final int SECTION_FLOOR = 3;
    private static final SoftwareRelease SOFTWARE_RELEASE = new SoftwareRelease(
            "spring-projects/spring-boot", "4.1.0", "notes", "https://example.com/release",
            LocalDateTime.now());
    private static final SavedBacklogPolicy SAVED_SHELF_ON = new SavedBacklogPolicy(true, 5, 30);

    private final MarketIntelJobTracker jobTracker = new MarketIntelJobTracker();
    private final MarketResearchService researchService = mock(MarketResearchService.class);
    private final LlmSynthesisPort synthesisPort = mock(LlmSynthesisPort.class);
    private final ReportStoragePort storagePort = mock(ReportStoragePort.class);
    private final EmailDeliveryPort emailPort = mock(EmailDeliveryPort.class);
    private final FeedbackPort feedbackPort = mock(FeedbackPort.class);
    private final ReportHistoryPort reportHistoryPort = mock(ReportHistoryPort.class);
    private final ReaderProfilePort readerProfilePort = mock(ReaderProfilePort.class);
    private final ReaderProfileDistillerPort readerProfileDistiller = mock(ReaderProfileDistillerPort.class);
    private final EditionDeliveryPort editionDeliveryPort = mock(EditionDeliveryPort.class);

    @BeforeEach
    void letAHealthyRunReachTheSend() {
        when(editionDeliveryPort.claim(any(), any())).thenReturn(true);
        when(synthesisPort.synthesize(any())).thenReturn(sampleReport());
        when(emailPort.send(any(), any(), any())).thenReturn(new EmailDeliveryReceipt("resend", "{}"));
        when(emailPort.sendQuotaAlert(any(), any())).thenReturn(new EmailDeliveryReceipt("resend", "{}"));
    }

    @Test
    void theDigestIsSentWithTheKeyOfItsEdition() {
        String jobId = "job-key-digest";
        jobTracker.track(ReportJob.pending(jobId));
        when(researchService.fetchAndFilter()).thenReturn(researchWith(ledger(FLOOR, 16, 0)));

        processor().process(jobId);

        ArgumentCaptor<LocalDate> claimed = ArgumentCaptor.forClass(LocalDate.class);
        verify(editionDeliveryPort).claim(claimed.capture(), eq(jobId));
        verify(emailPort).send(any(), any(), eq(DeliveryKey.digest(claimed.getValue())));
    }

    @Test
    void aFailureAlertIsSentWithTheKeyOfItsEditionAndRun() {
        String jobId = "job-key-alert";
        jobTracker.track(ReportJob.pending(jobId));
        when(researchService.fetchAndFilter()).thenReturn(researchWith(ledger(1, 18, 0)));

        processor().process(jobId);

        ArgumentCaptor<LocalDate> checked = ArgumentCaptor.forClass(LocalDate.class);
        verify(editionDeliveryPort).deliveredAt(checked.capture());
        verify(emailPort).sendQuotaAlert(any(), eq(DeliveryKey.failureAlert(checked.getValue(), jobId)));
    }

    @Test
    void aFailureAlertAfterAnExceptionBeforeDeliveryCarriesTheEditionAndRunInItsKey() {
        String jobId = "job-key-crash";
        jobTracker.track(ReportJob.pending(jobId));
        when(researchService.fetchAndFilter()).thenReturn(researchWith(ledger(FLOOR, 16, 0)));
        when(synthesisPort.synthesize(any())).thenThrow(new IllegalStateException("model unavailable"));

        processor().process(jobId);

        ArgumentCaptor<DeliveryKey> key = ArgumentCaptor.forClass(DeliveryKey.class);
        verify(emailPort).sendQuotaAlert(any(), key.capture());
        assertThat(key.getValue().value()).matches("\\d{4}-\\d{2}-\\d{2}/alert/" + jobId);
    }

    private static List<SourceFetchReport> ledger(int active, int failed, int disabled) {
        List<SourceFetchReport> reports = new ArrayList<>();
        for (int i = 0; i < active; i++) {
            reports.add(SourceFetchReport.success("active-" + i, 4, 12L));
        }
        for (int i = 0; i < failed; i++) {
            reports.add(SourceFetchReport.failed("down-" + i, 12L, "connection timeout"));
        }
        for (int i = 0; i < disabled; i++) {
            reports.add(SourceFetchReport.disabled("off-" + i));
        }
        return reports;
    }

    /**
     * Content in three sections, so the run reaches the source floor rather than being stopped by the
     * emptiness check or by N60's post-filter floor. Three is not arbitrary: it is the section floor,
     * so these cases exercise the breadth check they are about and nothing else.
     */
    private static ResearchResult researchWith(List<SourceFetchReport> ledger) {
        return ResearchResults.builder()
                .hackerNews(List.of(new HackerNewsPost("Java news", "https://example.com/java", 1200)))
                .rss(List.of(new RssItem("Release notes", "https://example.com/rss",
                        "what the feed said", "InfoQ")))
                .releases(List.of(SOFTWARE_RELEASE))
                .collectedAt(LocalDateTime.now())
                .rawCounts(RawCounts.builder().hackerNews(1).rss(1).build())
                .fetchReports(ledger)
                .build();
    }

    private static ReportData sampleReport() {
        return new ReportData("preview", "editorial", List.of("insight"),
                List.of(TestModels.digestItem("Java news", "https://example.com/java", "Hacker News",
                        "Java/JVM", "DISCUSSION", 8, 1200, "summary", "why it matters")));
    }

    private GenerateMarketReportProcessor processor() {
        return new GenerateMarketReportProcessor(
                jobTracker,
                researchService,
                synthesisPort,
                storagePort,
                emailPort,
                mock(EditionArchivePort.class),
                mock(RunSummaryPort.class),
                mock(EditionInputPort.class),
                mock(DependencyProfilePort.class),
                profile -> List.of(),
                new StackMatchService(),
                new CalibrationService(),
                new EolRadarService(new EolPolicy(false, 6, null, List.of())),
                new SavedBacklogService(SAVED_SHELF_ON),
                new ReadingTimeService(),
                new SelfCritiqueService(items -> CritiqueVerdict.NOTHING,
                        new SelfCritiquePolicy(false, false)),
                new SemanticClusteringService(texts -> List.of(),
                        new SemanticClusteringPolicy(false, false, 0.86, 4)),
                today -> List.of(),
                SAVED_SHELF_ON,
                new EditionDeliveryGuard(new DeliveryGuardPolicy(true), editionDeliveryPort),
                new SignalScoringService(ScoringPolicy.defaults()),
                feedbackPort,
                new FeedbackNudgePolicy(true, 30),
                reportHistoryPort,
                new WeeklyRecapService(),
                new SourceYieldService(),
                new TrendVelocityService(),
                new ReaderProfileService(readerProfilePort, readerProfileDistiller,
                        new ReaderProfilePolicy(false, 10, 7, 60)),
                new ReportHistoryPolicy(true, 21),
                new SourceFloorPolicy(FLOOR, SECTION_FLOOR),
                new RegulatoryRadarService(new RegulatoryRadarPolicy(false, 6, null, List.of())),
                new StackSecurityRadarService(profile -> List.of()),
                new EditionQualityGateService(new QualityGatePolicy(7)));
    }
}
