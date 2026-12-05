package pl.seniordeveloper.pulsedigest.modules.market_intel.application.command;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.CalibrationService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.EditionDeliveryGuard;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.EditionQualityGateService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.EolRadarService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.MarketIntelJobTracker;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.MarketResearchService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.ReaderProfileService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.ReadingTimeService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.RegulatoryRadarService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.SavedBacklogService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.SelfCritiqueService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.SemanticClusteringService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.SignalScoringService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.SourceYieldService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.StackMatchService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.StackSecurityRadarService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.TrendVelocityService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.WeeklyRecapService;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.DeliveryGuardPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.EolPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.FeedbackNudgePolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.QualityGatePolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.ReaderProfilePolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.RegulatoryRadarPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.ReportHistoryPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.SavedBacklogPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.ScoringPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.SelfCritiquePolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.SemanticClusteringPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.SourceFloorPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.CritiqueVerdict;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DigestItem;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.EmailDeliveryReceipt;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ExtractedArticle;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.HackerNewsPost;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.RawCounts;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ReportData;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ReportJob;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ResearchResult;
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
import pl.seniordeveloper.pulsedigest.testing.ResearchResults;
import pl.seniordeveloper.pulsedigest.testing.TestModels;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies that {@link EditionQualityGateService} runs after synthesis and before scoring/delivery.
 */
class GenerateMarketReportProcessorQualityGateTest {

    private final MarketIntelJobTracker jobTracker = new MarketIntelJobTracker();
    private final MarketResearchService researchService = mock(MarketResearchService.class);
    private final LlmSynthesisPort synthesisPort = mock(LlmSynthesisPort.class);
    private final ReportStoragePort storagePort = mock(ReportStoragePort.class);
    private final EmailDeliveryPort emailPort = mock(EmailDeliveryPort.class);
    private final EditionDeliveryPort editionDeliveryPort = mock(EditionDeliveryPort.class);

    @BeforeEach
    void setUp() {
        when(editionDeliveryPort.claim(any(), any())).thenReturn(true);
        when(emailPort.send(any(), any(), any())).thenReturn(new EmailDeliveryReceipt("resend", "{}"));
    }

    @Test
    void dropsDead404ItemsBeforeScoringAndDelivery() {
        String jobId = "job-quality-gate";
        jobTracker.track(ReportJob.pending(jobId));
        when(researchService.fetchAndFilter()).thenReturn(sampleResearch());

        DigestItem dead = TestModels.digestItem("Dead URL", "https://example.com/dead", "Hacker News",
                "Java/JVM", "NEWS", 9, 100, "summary", "why");
        DigestItem alive = TestModels.digestItem("Alive URL", "https://example.com/alive", "RSS/InfoQ",
                "AI/LLM", "NEWS", 8, 50, "summary", "why");

        ReportData synthesized = new ReportData("preview", "editorial", List.of("insight"), List.of(dead, alive))
                .withExtractedArticles(Map.of(
                        "https://example.com/dead", new ExtractedArticle(
                                "https://example.com/dead", "", null, 404, "http"),
                        "https://example.com/alive", new ExtractedArticle(
                                "https://example.com/alive", "Full text", Instant.now(), 200, "http")));
        when(synthesisPort.synthesize(any())).thenReturn(synthesized);

        processor().process(jobId);

        ArgumentCaptor<ReportData> sent = ArgumentCaptor.forClass(ReportData.class);
        verify(emailPort).send(sent.capture(), any(), any());
        assertThat(sent.getValue().items()).extracting(DigestItem::url)
                .containsExactly("https://example.com/alive");
        assertThat(sent.getValue().signals()).hasSize(1);
    }

    private static ResearchResult sampleResearch() {
        return ResearchResults.builder()
                .hackerNews(List.of(new HackerNewsPost("Dead URL", "https://example.com/dead", 100)))
                .rss(List.of(new RssItem("Alive URL", "https://example.com/alive", "body", "InfoQ")))
                .releases(List.of(new SoftwareRelease(
                        "spring-projects/spring-boot", "4.2.0", "notes", "https://example.com/rel",
                        LocalDateTime.now())))
                .collectedAt(LocalDateTime.now())
                .rawCounts(RawCounts.builder().hackerNews(1).rss(1).build())
                .fetchReports(List.of(
                        SourceFetchReport.success("HN", 1, 10L),
                        SourceFetchReport.success("RSS", 1, 10L),
                        SourceFetchReport.success("Releases", 1, 10L)))
                .build();
    }

    private GenerateMarketReportProcessor processor() {
        SavedBacklogPolicy savedPolicy = new SavedBacklogPolicy(true, 5, 30);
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
                new SavedBacklogService(savedPolicy),
                new ReadingTimeService(),
                new SelfCritiqueService(items -> CritiqueVerdict.NOTHING,
                        new SelfCritiquePolicy(false, false)),
                new SemanticClusteringService(texts -> List.of(),
                        new SemanticClusteringPolicy(false, false, 0.86, 4)),
                today -> List.of(),
                savedPolicy,
                new EditionDeliveryGuard(new DeliveryGuardPolicy(true), editionDeliveryPort),
                new SignalScoringService(ScoringPolicy.defaults()),
                mock(FeedbackPort.class),
                new FeedbackNudgePolicy(true, 30),
                mock(ReportHistoryPort.class),
                new WeeklyRecapService(),
                new SourceYieldService(),
                new TrendVelocityService(),
                new ReaderProfileService(mock(ReaderProfilePort.class), mock(ReaderProfileDistillerPort.class),
                        new ReaderProfilePolicy(false, 10, 7, 60)),
                new ReportHistoryPolicy(true, 21),
                new SourceFloorPolicy(3, 3),
                new RegulatoryRadarService(new RegulatoryRadarPolicy(false, 6, null, List.of())),
                new StackSecurityRadarService(profile -> List.of()),
                new EditionQualityGateService(new QualityGatePolicy(7)));
    }
}
