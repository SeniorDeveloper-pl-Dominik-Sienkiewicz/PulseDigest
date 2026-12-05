package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.ai;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class PromptItemSelectorTest {

    @Test
    void capsProductHuntItemsAtThree() {
        List<Map<String, Object>> items = IntStream.rangeClosed(1, 10)
                .mapToObj(i -> item("Product Hunt", i * 100))
                .toList();

        List<Map<String, Object>> selected = PromptItemSelector.selectTopItems(items);

        assertThat(selected)
                .hasSize(3)
                .extracting(m -> ((Number) m.get("engagement_score")).intValue())
                .containsExactly(1000, 900, 800);
    }

    @Test
    void capsHuggingFaceItemsAtFour() {
        List<Map<String, Object>> items = IntStream.rangeClosed(1, 10)
                .mapToObj(i -> item("Hugging Face", i * 50))
                .toList();

        List<Map<String, Object>> selected = PromptItemSelector.selectTopItems(items);

        assertThat(selected)
                .hasSize(4)
                .extracting(m -> ((Number) m.get("engagement_score")).intValue())
                .containsExactly(500, 450, 400, 350);
    }

    private static Map<String, Object> item(String source, int engagement) {
        return Map.of(
                "title", source + " item " + engagement,
                "url", "https://example.com/" + source.hashCode() + "/" + engagement,
                "source", source,
                "engagement_score", engagement);
    }
}
