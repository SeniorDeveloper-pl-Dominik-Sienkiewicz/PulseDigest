package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EditionExportReplayTest {
    private static final String HISTORY = """
            e1 2026-04-01 v1 delivered 100 1 1 0 0
            e2 2026-04-02 v1 delivered 200 1 0 1 0
            """;
    private static final String ITEMS = """
            e1 a tech search java src1 origin1 claim yes new correct 5
            e2 b tech search java src2 origin1 patch yes new NA 5
            e2 c tools compiler java src1 origin2 release yes new wrong 2
            e2 d tools compiler java src2 origin3 release yes new NA 2
            """;

    @Test
    void replaysBothProfilesOnIdenticalPoolsWithoutUsingLaterLabels() {
        final String past = replay("a 2026-04-01 up", ITEMS);
        assertThat(past).contains("replay e2 3 balanced c,b useful b,c");
        final String cutoff = replay("a 2026-04-02 up", ITEMS);
        assertThat(cutoff).contains("replay e2 3 balanced c,b useful c,b");
        assertThat(replay("a 2026-04-03 down\nb 2026-04-02 up", ITEMS.replace("correct", "wrong")))
                .isEqualTo(cutoff);
    }

    private static String replay(String votes, String items) {
        return EditionExportInsights.report(HISTORY.replace(' ', '\t'), items.replace(' ', '\t'),
                votes.replace(' ', '\t'), "10", "0").lines().filter(line -> line.startsWith("replay "))
                .collect(java.util.stream.Collectors.joining("\n"));
    }
}
