package pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ResearchResultWebSearchTest {

    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    void legacyEditionInputWithoutWebSearchHitsDeserializesToEmptyList() throws Exception {
        String legacy = """
                {
                  "tweets": [], "hackerNewsPosts": [], "githubRepos": [], "rssItems": [],
                  "redditPosts": [], "papers": [], "releases": [], "huggingFaceModels": [],
                  "productHuntPosts": [], "securityAdvisories": [], "jepUpdates": [],
                  "cncfProjectUpdates": [], "radarEntries": [], "conferenceTalks": [],
                  "labAnnouncements": [], "socialPosts": [],
                  "collectedAt": "2026-05-14T10:00:00"
                }
                """;

        ResearchResult restored = mapper.readValue(legacy, ResearchResult.class);

        assertThat(restored.webSearchHits()).isEmpty();
    }
}
