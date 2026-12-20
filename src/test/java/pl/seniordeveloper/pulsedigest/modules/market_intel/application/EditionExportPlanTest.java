package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class EditionExportPlanTest {
    private static final String HISTORY = "one 2026-04-01 v1 delivered 125 2 1 1 0".replace(' ', '\t');
    private static final String ITEMS = """
            one a tech search java src wire claim yes new NA 5
            one b tech search java mirror other claim yes new NA 5
            """.replace(' ', '\t');
    private static final String UPDATE = "fix tech search src wire patch yes 5 100\n";
    private static final String POOL = UPDATE + """
            copy tech search low wire patch yes 5 250
            independent tech search low second patch yes 5 150
            fresh tech compiler low NA release yes 5 200
            repeat tech search mirror other claim yes 5 50
            reversal tech search low third claim no 5 80
            """;

    @Test
    void selectsFreshEvidenceAndRetainsIndependentOriginsInCostSimulation() {
        final String result = plan(POOL);
        assertThat(result).contains("pick fresh compiler", "pick fix search", "update patch",
                "review repeat", "review reversal", "duplicate copy fix", "tokens 830 580 saved 250 USD 0.000625",
                "quality 100.00", "quality 50.00").doesNotContain("duplicate independent");
        assertThat(result.indexOf("pick fresh")).isLessThan(result.indexOf("pick fix"));
        assertThat(plan(String.join("\n", POOL.lines().toList().reversed()))).isEqualTo(result);
    }

    @Test
    void limitsSelectionToFiveDistinctTopicsAndKeepsUnknownOrigins() {
        final StringBuilder rows = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            rows.append("item" + i + " tech topic" + i + " src NA proposal yes 5 10\n");
        }
        rows.append("extra tech topic1 src NA proposal yes 5 10\n");
        assertThat(plan(rows.toString())).contains("tokens 70 70 saved 0", "pick extra topic1").doesNotContain("pick item5");
        assertThat(plan(rows.toString()).lines().filter(line -> line.startsWith("pick "))).hasSize(5);
        assertThat(plan("")).contains("selection NA", "tokens 0 0 saved 0");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "NA", "100000000", "1.5"})
    void rejectsInvalidTokenCounts(String value) {
        assertThatIllegalArgumentException().isThrownBy(() -> plan(UPDATE.replace("100", value)));
    }

    @Test
    void rejectsDuplicatesPrivateContentInvalidDatesAndRates() {
        assertThatIllegalArgumentException().isThrownBy(() -> plan(UPDATE + UPDATE));
        assertThatIllegalArgumentException().isThrownBy(() -> plan(UPDATE.replace("patch", "<script>")));
        assertThatIllegalArgumentException().isThrownBy(() -> plan(UPDATE.replace("fix", "a")));
        assertThatIllegalArgumentException().isThrownBy(() ->
                EditionExportInsights.plan(HISTORY, ITEMS, "", "", "2026-04-01", "1"));
        assertThatIllegalArgumentException().isThrownBy(() ->
                EditionExportInsights.plan(HISTORY, ITEMS, "", "", "2026-04-02", "-1"));
    }

    private static String plan(String rows) {
        return EditionExportInsights.plan(HISTORY, ITEMS, "", rows.replace(' ', '\t'), "2026-04-02", "2.50");
    }
}
