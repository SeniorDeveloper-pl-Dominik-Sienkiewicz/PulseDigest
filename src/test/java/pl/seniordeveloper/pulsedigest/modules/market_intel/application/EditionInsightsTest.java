package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class EditionInsightsTest {
    private static final String ONE = "E 2026-04-01 v1 delivered 120 2 2 0 0\nI alpha search java up 1\n";

    private String report(String input) {
        return EditionInsights.render(input.replace(' ', '\t'));
    }

    @Test
    void separatesFeedbackFromProfileAndChargesOnlyUsefulItems() {
        assertThat(report(ONE + "I alpha rust rust down 1\nI beta cloud java up 3\nI gamma news js none 4\n"))
                .contains("section alpha 1/2", "section beta 1/1", "section gamma NA",
                        "simulation beta alpha", "usd_per_useful 0.6000")
                .doesNotContain("simulation beta alpha gamma");
        assertThat(report(ONE.replace("up", "none"))).contains("usd_per_useful NA", "simulation NA");
        assertThat(report(ONE.replace("120", "NA"))).contains("usd_per_useful NA");
    }

    @Test
    void comparesAdjacentUtcWindowsAndResetsStreaksOnGaps() {
        String data = ONE + """
                E 2026-04-02 v1 delivered 0 1 1 0 0
                I alpha other java up 1
                E 2026-04-08 v1 delivered 0 1 1 0 0
                I alpha search java up 1
                I alpha new go none 1
                """;
        assertThat(report(data)).contains("topic search 2 1 2026-04-01", "added new search", "removed other",
                "technology 7 java 2/2 1/1", "technology 7 go 1/2 0/1", "technology 30 java 3/3 NA",
                "technology 90 java 3/3 NA");
        assertThat(report(ONE)).contains("comparison NA");
    }

    @Test
    void requiresIndependentOriginsForTheSameProposition() {
        assertThat(report(ONE + "C release wire yes\nC release journal no\nC price wire no\n"))
                .contains("conflict release").doesNotContain("conflict price");
        assertThat(report(ONE + "C release wire yes\nC release journal yes\n")).doesNotContain("conflict release");
    }

    @Test
    void excludesFeedbackAndCostsFromAnEarlierConfiguration() {
        assertThat(report(ONE + "E 2026-04-02 v2 delivered 500 1 1 0 0\nI beta rust rust up 2\n"))
                .contains("usd_per_useful 5.0000", "comparison NA").doesNotContain("section alpha");
    }

    private String five() {
        StringBuilder input = new StringBuilder();
        for (int day = 1; day <= 5; day++) {
            input.append(ONE.replace("04-01", "04-0" + day));
        }
        return input.toString();
    }

    @Test
    void qualifiesOnlyFiveCompleteEditionsForReview() {
        assertThat(report(five())).contains("review READY 5", "topic search 5 5");
        assertThat(report(five().substring(ONE.length()))).contains("review HOLD 4");
        assertThat(report(five().replaceFirst("v1", "v2"))).contains("review HOLD 4");
        assertThat(report("E 2026-03-31 v1 failed NA NA NA NA NA\n" + five())).contains("review READY 5");
        assertThat(report(five() + "E 2026-04-06 v1 skipped NA NA NA NA NA\n")).contains("review HOLD 0");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2 1 1 0", "2 1 0 1", "2 1 0 0", "0 0 0 0", "NA NA NA NA"})
    void refusesWrongUnresolvedSparseOrIncompleteAssessments(String counts) {
        assertThat(report(five().replaceFirst("2 2 0 0", counts))).contains("review HOLD");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "I alpha search java up 1\n", "I beta search go down 1\n",
            "C rate wire yes\nC rate wire no\n", "I alpha raw@email java up 1\n", "I alpha abc java up 2\n",
            "E 2026-04-01 v1 delivered 0 1 1 0 0\n", "E 2026-04-02 v1 delivered 0 1 2 0 0\nI a b c up 1\n",
            "E 2026-04-02 v1 delivered 0 1 1 0 0\n", "I alpha abc java up -1\n", "C a b yes extra\n"})
    void rejectsDuplicateInconsistentOrMalformedEvidence(String extra) {
        assertThatIllegalArgumentException().isThrownBy(() -> report(extra.isEmpty() ? "" : ONE + extra));
    }
}
