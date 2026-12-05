package pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model;

import pl.seniordeveloper.pulsedigest.testing.TestModels;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DigestItemTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void deserializesWhyItMattersFromSnakeCaseJson() throws Exception {
        String json = """
                {
                  "title": "Spring Boot 4.1",
                  "url": "https://example.com",
                  "source": "GitHub Releases",
                  "category": "Java/JVM",
                  "type": "RELEASE",
                  "score": 9,
                  "engagement_score": 100,
                  "summary": "New release",
                  "why_it_matters": "Upgrade unlocks virtual-thread pinning fixes"
                }
                """;

        DigestItem item = objectMapper.readValue(json, DigestItem.class);

        assertThat(item.whyItMatters()).isEqualTo("Upgrade unlocks virtual-thread pinning fixes");
    }

    @Test
    void deserializesTopicKeyFromSnakeCaseJson() throws Exception {
        String json = """
                {
                  "title": "t", "url": "https://x", "category": "AI/LLM", "type": "RELEASE",
                  "score": 9, "summary": "s", "topic_key": "model-context-protocol"
                }
                """;

        DigestItem item = objectMapper.readValue(json, DigestItem.class);

        assertThat(item.topicKey()).isEqualTo("model-context-protocol");
    }

    @Test
    void nineArgConstructorLeavesTopicKeyNull() {
        DigestItem item = TestModels.digestItem("t", "https://x", "GitHub", "Java", "RELEASE", 8, 50, "s", null);

        assertThat(item.topicKey()).isNull();
    }

    @Test
    void whyItMattersIsNullWhenAbsentFromJson() throws Exception {
        String json = """
                {
                  "title": "t", "url": "https://x", "source": "GitHub",
                  "category": "Java", "type": "RELEASE", "score": 8,
                  "engagement_score": 50, "summary": "s"
                }
                """;

        DigestItem item = objectMapper.readValue(json, DigestItem.class);

        assertThat(item.whyItMatters()).isNull();
        assertThat(item.signal()).isNull();
        assertThat(item.action()).isNull();
        assertThat(item.contentVerified()).isNull();
    }

    @Test
    void deserializesSignalActionAndContentVerifiedFromJson() throws Exception {
        String json = """
                {
                  "title": "DORA enforcement starts",
                  "url": "https://example.com/dora",
                  "source": "RSS/Prawo",
                  "category": "Regulatory/PL-EU",
                  "type": "OPINION",
                  "score": 8,
                  "engagement_score": null,
                  "summary": "100% of Polish banks must report ICT incidents within 24h.",
                  "why_it_matters": null,
                  "topic_key": "dora-ict-reporting",
                  "signal": "B2B compliance tooling gap for mid-market fintechs",
                  "action": "Map ICT incident logging to DORA template",
                  "content_verified": true
                }
                """;

        DigestItem item = objectMapper.readValue(json, DigestItem.class);

        assertThat(item.signal()).isEqualTo("B2B compliance tooling gap for mid-market fintechs");
        assertThat(item.action()).isEqualTo("Map ICT incident logging to DORA template");
        assertThat(item.contentVerified()).isTrue();
    }

    @Test
    void withTopicKeyAndWithContentVerifiedPreserveOtherFields() {
        DigestItem item = new DigestItem(
                "Title", "https://example.com", "GitHub", "Java/JVM", "RELEASE",
                9, 42, "Summary", "Legacy why", "old-key", "Signal", "Action", false);

        DigestItem rekeyed = item.withTopicKey("new-key");
        DigestItem verified = rekeyed.withContentVerified(true);

        assertThat(rekeyed.topicKey()).isEqualTo("new-key");
        assertThat(rekeyed.signal()).isEqualTo("Signal");
        assertThat(rekeyed.action()).isEqualTo("Action");
        assertThat(rekeyed.contentVerified()).isFalse();

        assertThat(verified.topicKey()).isEqualTo("new-key");
        assertThat(verified.signal()).isEqualTo("Signal");
        assertThat(verified.action()).isEqualTo("Action");
        assertThat(verified.contentVerified()).isTrue();
    }
}
