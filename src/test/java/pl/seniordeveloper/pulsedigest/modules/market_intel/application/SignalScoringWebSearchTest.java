package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import org.junit.jupiter.api.Test;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.ScoringPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DigestItem;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.Signal;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SignalRank;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SourceDomain;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SignalScoringWebSearchTest {

    private final SignalScoringService service = new SignalScoringService(ScoringPolicy.defaults());

    private static DigestItem topicItem(String source, String url, String topicKey) {
        return new DigestItem(
                "title", url, source, "Market", "NEWS", 7, 0, "summary", null, topicKey, null, null, null);
    }

    @Test
    void twoWebSearchEnginesOnSameTopicCountAsOneDomainAndNeverPromoteToCritical() {
        DigestItem fromTavily = topicItem("WebSearch/market", "https://example.com/report-1", "saas-pricing-2026");
        DigestItem fromGemini = topicItem("WebSearch/market", "https://example.com/report-2", "saas-pricing-2026");

        List<Signal> result = service.score(List.of(fromTavily, fromGemini));

        assertThat(result)
                .hasSize(2)
                .allSatisfy(signal -> {
                    assertThat(signal.sourceDomains()).containsExactly(SourceDomain.MARKET);
                    assertThat(signal.rank()).isNotEqualTo(SignalRank.CRITICAL);
                });
    }

    @Test
    void webSearchMarketPlusTwoIndependentDomainsPromotesToCritical() {
        DigestItem fromWebSearch = topicItem("WebSearch/market", "https://example.com/report-1", "saas-pricing-2026");
        DigestItem fromGithub = topicItem("GitHub", "https://github.com/org/repo", "saas-pricing-2026");
        DigestItem fromHn = topicItem("Hacker News", "https://news.ycombinator.com/item?id=1", "saas-pricing-2026");

        List<Signal> result = service.score(List.of(fromWebSearch, fromGithub, fromHn));

        assertThat(result)
                .hasSize(3)
                .allSatisfy(signal -> {
                    assertThat(signal.sourceDomains())
                            .containsExactlyInAnyOrder(SourceDomain.MARKET, SourceDomain.CODE, SourceDomain.BUSINESS);
                    assertThat(signal.rank()).isEqualTo(SignalRank.CRITICAL);
                });
    }
}
