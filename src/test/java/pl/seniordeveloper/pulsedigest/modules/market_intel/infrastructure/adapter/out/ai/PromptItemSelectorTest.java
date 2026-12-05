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

    @Test
    void capsWebSearchItemsAtFifteen() {
        List<Map<String, Object>> items = IntStream.rangeClosed(1, 20)
                .mapToObj(i -> item("WebSearch/market", i))
                .toList();

        List<Map<String, Object>> selected = PromptItemSelector.selectTopItems(items);

        assertThat(selected).hasSize(15);
    }

    @Test
    void reservesRegulatoryAndMarketSlotsWhenOverflowingTotalCap() {
        java.util.List<Map<String, Object>> items = new java.util.ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            items.add(item("RSS/InfoQ", 50_000 + i));
        }
        for (int i = 1; i <= 20; i++) {
            items.add(item("Twitter/X", 50_000 + i));
        }
        for (int i = 1; i <= 15; i++) {
            items.add(item("Reddit/r/java", 50_000 + i));
        }
        for (int i = 1; i <= 10; i++) {
            items.add(item("Hacker News", 50_000 + i));
        }
        for (int i = 1; i <= 10; i++) {
            items.add(item("GitHub", 50_000 + i));
        }
        for (int i = 1; i <= 10; i++) {
            items.add(item("GitHub Releases", 50_000 + i));
        }
        for (int i = 1; i <= 10; i++) {
            items.add(item("Anthropic News", 50_000 + i));
        }
        for (int i = 1; i <= 5; i++) {
            items.add(item("WebSearch/regulatory", i));
        }
        for (int i = 1; i <= 5; i++) {
            items.add(item("WebSearch/market", i));
        }

        List<Map<String, Object>> selected = PromptItemSelector.selectTopItems(items, 100);

        long regulatoryAndMarketCount = selected.stream()
                .map(m -> (String) m.get("source"))
                .filter(s -> s.startsWith("WebSearch/regulatory") || s.startsWith("WebSearch/market"))
                .count();

        assertThat(selected).hasSize(100);
        assertThat(regulatoryAndMarketCount).isGreaterThanOrEqualTo(8);
    }

    private static Map<String, Object> item(String source, int engagement) {
        return Map.of(
                "title", source + " item " + engagement,
                "url", "https://example.com/" + source.hashCode() + "/" + engagement,
                "source", source,
                "engagement_score", engagement);
    }
}
