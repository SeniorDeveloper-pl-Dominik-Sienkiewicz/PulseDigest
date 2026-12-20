package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class EditionExportInsightsTest {
    private static final String EDITIONS = """
            e1 2026-04-01 v1 delivered 100 1 1 0 0
            e2 2026-04-02 v1 delivered 200 1 0 1 0
            e3 2026-04-08 v1 delivered 300 1 1 0 0
            """;
    private static final String ITEMS = """
            e1 a tech search java src1 origin1 claim yes new correct 2
            e2 b tech search java src2 origin1 claim yes same NA 2
            e3 c tech search java src2 origin1 claim yes same NA 2
            """;
    private static final String FEEDBACK = "a 2026-04-02 up\nb 2026-04-08 down\nc 2026-04-08 up\n";

    private static String tsv(String data) {
        return data.replace(' ', '\t');
    }

    @Test
    void joinsExportsAndReportsEvidenceWithoutLeakingFutureVotes() {
        String report = EditionExportInsights.report(tsv(EDITIONS), tsv(ITEMS), tsv(FEEDBACK), "10.00", "2");
        assertThat(report).contains("topic-window 7 search 2/2 1/1 stable", "source src1 1/1 1/1",
                "source src2 1/2 NA", "recurrence search repeat", "simulation e1 NA", "simulation e2 NA",
                "simulation e3 tech", "budget 6.00 10.00 10.00 AT_LIMIT", "config v1 3/3 2/3 2/3");
        assertThat(EditionInsights.render(EditionExportInsights.worksheet(tsv(EDITIONS), tsv(ITEMS), tsv(FEEDBACK))))
                .contains("review HOLD 3", "section tech 2/3");
    }

    @Test
    void rejectsAReplayedGeneratedVote() {
        final String sameTopic = ITEMS + "e3 d tech search java src3 origin2 claim yes same NA 2\n";
        final String worksheet = EditionExportInsights.worksheet(tsv(EDITIONS), tsv(sameTopic), tsv(FEEDBACK));
        assertThat(EditionInsights.render(worksheet)).contains("section tech 2/3");
        final String replay = worksheet.lines().filter(line -> line.startsWith("X\t")).findFirst().orElseThrow();
        assertThatIllegalArgumentException().isThrownBy(() -> EditionInsights.render(worksheet + replay + "\n"));
    }

    @Test
    void distinguishesNoveltyAndSyndicationFromIndependentEvidence() {
        final String syndicated = ITEMS + "e3 d tech search java src3 origin1 claim yes same NA 2\n";
        assertThat(EditionExportInsights.report(tsv(EDITIONS), tsv(syndicated), "", "10", "2"))
                .contains("recurrence search repeat", "source src3 NA NA", "topic-window 7 search 2/2 1/1 stable");
        final String independent = syndicated.replace("src3 origin1", "src3 origin2");
        assertThat(EditionExportInsights.report(tsv(EDITIONS), tsv(independent), "", "9", "2"))
                .contains("source src3 NA 1/1", "budget 6.00 10.00 9.00 OVER");
        assertThat(EditionExportInsights.report(tsv(EDITIONS), tsv(ITEMS.replace("same NA 2", "NA NA 2")), "", "11", "2"))
                .contains("recurrence search NA", "budget 6.00 10.00 11.00 UNDER");
        assertThat(EditionExportInsights.report(tsv(EDITIONS), tsv(ITEMS.replace("same NA 2", "new NA 2")), "", "11", "2"))
                .contains("recurrence search new");
    }

    @Test
    void comparesDeliveredIssueRatesAndHandlesMissingCosts() {
        final String additional = ITEMS + "e3 d tech compiler java src3 NA NA NA new NA 2\n";
        assertThat(EditionExportInsights.report(tsv(EDITIONS.replace("100", "NA")), tsv(additional), "", "10", "2"))
                .contains("topic-window 7 compiler 1/2 0/1 rising", "topic-window 30 compiler 1/3 NA NA", "budget NA NA 10.00 NA");
        assertThat(EditionExportInsights.report(tsv(EDITIONS), tsv(ITEMS.replace("e3 c tech search", "e3 c tech compiler")),
                "", "10", "2")).contains("topic-window 7 search 1/2 1/1 falling");
    }

    @Test
    void joinsUnorderedExportsAndRejectsImpossibleObservationDatesAndCosts() {
        final String unordered = EDITIONS.lines().sorted(java.util.Comparator.reverseOrder())
                .collect(java.util.stream.Collectors.joining("\n"));
        assertThat(EditionExportInsights.worksheet(tsv(unordered), tsv(ITEMS), tsv(FEEDBACK)))
                .startsWith("E\t2026-04-01");
        assertThatIllegalArgumentException().isThrownBy(() -> EditionExportInsights.worksheet(
                tsv(EDITIONS), tsv(ITEMS), tsv(FEEDBACK.replace("2026-04-02 up", "2026-03-31 up"))));
        assertThatIllegalArgumentException().isThrownBy(() -> EditionExportInsights.worksheet(
                tsv(EDITIONS), tsv(ITEMS).repeat(10000), ""));
        assertThatIllegalArgumentException().isThrownBy(() -> EditionExportInsights.report(
                tsv(EDITIONS), tsv(ITEMS), tsv(FEEDBACK), "-1", "2"));
        assertThatIllegalArgumentException().isThrownBy(() -> EditionExportInsights.report(
                tsv(EDITIONS), tsv(ITEMS), tsv(FEEDBACK), "10", "32"));
        assertThatIllegalArgumentException().isThrownBy(() -> EditionExportInsights.worksheet(
                tsv(EDITIONS), tsv(ITEMS + "e3 d tech search java src3 origin1 claim no same NA 2\n"), ""));
    }

    @Test
    void rejectsDuplicateDanglingAndPrivateAliases() {
        assertThatIllegalArgumentException().isThrownBy(() -> EditionExportInsights.worksheet(
                tsv(EDITIONS), tsv(ITEMS), tsv(FEEDBACK + "a 2026-04-02 down\n")));
        assertThatIllegalArgumentException().isThrownBy(() -> EditionExportInsights.worksheet(
                tsv(EDITIONS), tsv(ITEMS), tsv(FEEDBACK + "missing 2026-04-02 up\n")));
        assertThatIllegalArgumentException().isThrownBy(() -> EditionExportInsights.worksheet(
                tsv(EDITIONS), tsv(ITEMS.replace("src1", "https://private")), tsv(FEEDBACK)));
    }
}
