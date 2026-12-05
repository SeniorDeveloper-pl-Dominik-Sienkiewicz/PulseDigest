package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.ai;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.ArticleFetchPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.ReaderProfilePolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ExtractedArticle;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.LabAnnouncement;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ReaderProfile;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ResearchResult;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SavedItem;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.ArticleContentPort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.FeedbackPort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.PublishedUrlsPort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.ReaderProfilePort;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.DedupProperties;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.FeedbackProperties;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.InterestProfileProperties;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.PreScoringProperties;
import pl.seniordeveloper.pulsedigest.testing.ResearchResults;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ReportPromptBuilderDeepFetchTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void buildPromptEnrichesShortlistedItemsAndExposesExtractedArticles() throws Exception {
        ArticleContentPort contentPort = url -> Optional.of(new ExtractedArticle(
                url, "Full article text with 99% accuracy.", Instant.parse("2026-12-04T12:00:00Z"), 200, "http"));
        ShortlistArticleEnricher enricher = new ShortlistArticleEnricher(
                contentPort, new ArticleFetchPolicy(true, 15, 3000, 200, 10), Runnable::run);
        ReportPromptBuilder builder = new ReportPromptBuilder(objectMapper, noPublishedHistory(),
                new DedupProperties(true, 10), new InterestProfileProperties("Test Persona", List.of("java")),
                noFeedback(), new FeedbackProperties(true, 30, "", ""),
                candidates -> Map.of(), new PreScoringProperties(false, 50),
                noReaderProfile(), new ReaderProfilePolicy(false, 10, 7, 60),
                enricher);

        LocalDateTime now = LocalDateTime.parse("2026-05-14T10:00:00");
        ResearchResult research = ResearchResults.builder()
                .labAnnouncements(List.of(new LabAnnouncement(
                        "Claude 5 released", "https://www.anthropic.com/news/claude-5",
                        "New frontier model", "Anthropic News", now)))
                .collectedAt(now)
                .build();

        PromptPayload promptPayload = builder.buildPrompt(research);

        assertThat(promptPayload.extractedArticles()).containsKey("https://www.anthropic.com/news/claude-5");
        String json = promptPayload.userPrompt().substring(promptPayload.userPrompt().indexOf("["));
        List<Map<String, Object>> items = objectMapper.readValue(json, new TypeReference<>() {
        });
        assertThat(items.getFirst().get("article_excerpt")).asString()
                .contains("<untrusted_article url=\"https://www.anthropic.com/news/claude-5\">")
                .contains("Full article text with 99% accuracy.");
    }

    private static PublishedUrlsPort noPublishedHistory() {
        return new PublishedUrlsPort() {
            @Override
            public Set<String> recentlyPublishedUrls(int lookbackDays) {
                return Set.of();
            }

            @Override
            public List<String> recentlyPublishedTitles(int lookbackDays, int maxTitles) {
                return List.of();
            }
        };
    }

    private static FeedbackPort noFeedback() {
        return new FeedbackPort() {
            @Override
            public Set<String> downvotedUrls(int lookbackDays) {
                return Set.of();
            }

            @Override
            public Set<String> upvotedUrls(int lookbackDays) {
                return Set.of();
            }

            @Override
            public List<SavedItem> savedItems(int lookbackDays) {
                return List.of();
            }

            @Override
            public Map<String, Integer> netVotesBySource(int lookbackDays) {
                return Map.of();
            }

            @Override
            public Map<String, Integer> netVotesByCategory(int lookbackDays) {
                return Map.of();
            }
        };
    }

    private static ReaderProfilePort noReaderProfile() {
        return new ReaderProfilePort() {
            @Override
            public Optional<ReaderProfile> latest() {
                return Optional.empty();
            }

            @Override
            public void save(ReaderProfile p) {
                throw new UnsupportedOperationException();
            }
        };
    }
}
