package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class EditionExportHtmlTest {
    private static final String HISTORY = "one 2026-04-01 v1 delivered 125 2 1 1 0".replace(' ', '\t');
    private static final String ITEMS = "one a tech search java src wire claim yes new correct 5".replace(' ', '\t');

    @Test
    void reportsQualitySourceEvidenceAndObservedSpendEvenWithoutForecast() {
        assertThat(EditionExportInsights.html(HISTORY, ITEMS, "a\t2026-04-02\tup"))
                .contains("one", "1/2", "src", "1/1", "1.25 USD", "replay one 1 balanced a useful a")
                .doesNotContain("http:", "https:", "<script");
        assertThatIllegalArgumentException().isThrownBy(() ->
                EditionExportInsights.html(HISTORY, ITEMS.replace("src", "<script>"), ""));
    }
}
