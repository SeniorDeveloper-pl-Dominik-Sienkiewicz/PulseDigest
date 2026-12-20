package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EditionExportChangesTest {
    private static final String HISTORY = """
            e1 2026-04-01 v1 delivered 100 1 1 0 0
            e2 2026-04-02 v1 failed NA NA NA NA NA
            e3 2026-04-03 v1 delivered 200 1 0 1 0
            """;
    private static final String ITEMS = """
            e1 a tech search java src1 wire claim yes new correct 5
            e1 b tech source java src1 wire old yes new NA 5
            e3 c tech search java src1 wire fix yes new NA 5
            e3 d tech tools java src2 wire tool yes new NA 5
            e3 e tech search java src2 wire claim yes same NA 5
            """;

    @Test
    void explainsChangesSinceLastDeliveredEditionAndFlagsOpposingClaims() {
        assertThat(changes(ITEMS)).contains("Co zmieniło się od ostatniego wydania?", "e1 → e3",
                "search · nowa teza fix", "tools · nowy temat", "source · brak w bieżącym wydaniu")
                .doesNotContain("search · nowa teza claim");
        assertThat(changes(ITEMS.replace("claim yes same", "claim no same")))
                .contains("search · zmiana stanowiska claim");
    }

    private static String changes(String items) {
        return EditionExportInsights.html(HISTORY.replace(' ', '\t'), items.replace(' ', '\t'), "");
    }
}
