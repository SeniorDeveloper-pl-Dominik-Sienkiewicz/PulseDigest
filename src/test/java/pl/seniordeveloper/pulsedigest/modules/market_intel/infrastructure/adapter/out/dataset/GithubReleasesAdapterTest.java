package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.dataset;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SoftwareRelease;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.GithubApiProperties;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.GithubReleasesProperties;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GithubReleasesAdapterTest {

    private static final String RELEASES_JSON = """
            [
              {
                "tag_name": "v3.5.0",
                "name": "Spring Boot 3.5.0",
                "html_url": "https://github.com/spring-projects/spring-boot/releases/tag/v3.5.0",
                "body": "## What's New\\n- Virtual thread improvements\\n- Spring AI integration updates",
                "published_at": "2099-05-01T08:00:00Z",
                "prerelease": false,
                "draft": false
              },
              {
                "tag_name": "v3.5.0-RC1",
                "name": "Spring Boot 3.5.0-RC1",
                "html_url": "https://github.com/spring-projects/spring-boot/releases/tag/v3.5.0-RC1",
                "body": "Release candidate",
                "published_at": "2099-04-20T08:00:00Z",
                "prerelease": true,
                "draft": false
              },
              {
                "tag_name": "v3.4.0-DRAFT",
                "name": "Draft",
                "html_url": "https://github.com/spring-projects/spring-boot/releases/tag/draft",
                "body": "Draft release",
                "published_at": "2099-04-19T08:00:00Z",
                "prerelease": false,
                "draft": true
              }
            ]
            """;

    private GithubReleasesAdapter adapter;

    @BeforeEach
    void setUp() {
        GithubReleasesProperties props =
                new GithubReleasesProperties(
                        List.of("spring-projects/spring-boot"), 48);
        adapter = new GithubReleasesAdapter(props, new ObjectMapper(), new GithubApiProperties(""));
    }

    @Test
    void parsesOnlyNonPrereleaseNonDraftReleases() {
        List<SoftwareRelease> releases = adapter.parseReleases(
                RELEASES_JSON, "spring-projects/spring-boot", 0);

        assertThat(releases).hasSize(1);
        SoftwareRelease release = releases.get(0);
        assertThat(release.repoFullName()).isEqualTo("spring-projects/spring-boot");
        assertThat(release.version()).isEqualTo("v3.5.0");
        assertThat(release.url()).isEqualTo("https://github.com/spring-projects/spring-boot/releases/tag/v3.5.0");
        assertThat(release.releaseNotesExcerpt()).contains("Virtual thread");
    }

    @Test
    void truncatesReleaseNotesTo300Chars() {
        String longBody = "x".repeat(400);
        String json = """
                [{"tag_name":"v1.0.0","name":"v1.0.0",
                  "html_url":"https://github.com/test/repo/releases/tag/v1.0.0",
                  "body":"%s","published_at":"2099-05-01T08:00:00Z",
                  "prerelease":false,"draft":false}]
                """.formatted(longBody);

        List<SoftwareRelease> releases = adapter.parseReleases(json, "test/repo", 0);

        assertThat(releases).hasSize(1);
        assertThat(releases.get(0).releaseNotesExcerpt().length()).isLessThanOrEqualTo(300);
    }

    @Test
    void excludesReleasesOlderThanLookbackWindow() {
        String json = """
                [{"tag_name":"v1.0.0","name":"v1.0.0",
                  "html_url":"https://github.com/test/repo/releases/tag/v1.0.0",
                  "body":"Old release","published_at":"2020-01-01T08:00:00Z",
                  "prerelease":false,"draft":false}]
                """;

        List<SoftwareRelease> releases = adapter.parseReleases(json, "test/repo", 24);

        assertThat(releases).isEmpty();
    }

    @Test
    void returnsEmptyListForMalformedJson() {
        List<SoftwareRelease> releases = adapter.parseReleases("NOT JSON", "test/repo", 0);
        assertThat(releases).isEmpty();
    }

    /**
     * Given patch releases, when they carry no security fix, then they stay out: a patch is bug
     * fixes and stability work, which self-critique flagged in nearly every edition (Quarkus 4.0.1,
     * Kubernetes v1.37.3). A patch that fixes a vulnerability still comes through.
     */
    @Test
    void skipsPatchReleasesUnlessTheyFixAVulnerability() {
        assertThat(adapter.parseReleases(release("v1.37.3", "Bug fixes and stability improvements."), "k/k", 0))
                .isEmpty();
        assertThat(adapter.parseReleases(release("jdk-25.0.1", "Assorted fixes."), "oracle/graal", 0))
                .isEmpty();
        assertThat(adapter.parseReleases(release("4.0.1", "Fixes CVE-2026-12345 in the HTTP layer."), "q/q", 0))
                .extracting(SoftwareRelease::version).containsExactly("4.0.1");
        assertThat(adapter.parseReleases(release("v3.6.0", "New features."), "s/s", 0))
                .extracting(SoftwareRelease::version).containsExactly("v3.6.0");
        assertThat(adapter.parseReleases(release("b7123", "Build."), "ggml-org/llama.cpp", 0))
                .extracting(SoftwareRelease::version).containsExactly("b7123");
    }

    private static String release(String tag, String body) {
        return """
                [{"tag_name":"%s","name":"%s",
                  "html_url":"https://github.com/test/repo/releases/tag/%s",
                  "body":"%s","published_at":"2099-05-01T08:00:00Z",
                  "prerelease":false,"draft":false}]
                """.formatted(tag, tag, tag, body);
    }
}
