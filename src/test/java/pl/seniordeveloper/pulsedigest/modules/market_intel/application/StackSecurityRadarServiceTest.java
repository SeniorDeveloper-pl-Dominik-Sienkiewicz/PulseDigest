package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import org.junit.jupiter.api.Test;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DependencyCoordinate;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DependencyProfile;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SecurityAdvisory;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.StackComponent;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.StackVulnerability;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.VulnerabilityRadarPort;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class StackSecurityRadarServiceTest {

    @Test
    void returnsEmptyWhenProfileIsEmpty() {
        var service = new StackSecurityRadarService(profile -> List.of(
                vuln("CVE-2026-0001", "Maven", "a:b", "1.0", "1.1", "CRITICAL")));

        assertThat(service.scan(DependencyProfile.empty(), List.of())).isEmpty();
        assertThat(service.scan(null, List.of())).isEmpty();
    }

    @Test
    void deduplicatesSameIdAcrossOsvAndGithubKeepingFixedVersion() {
        var osvMatch = vuln("GHSA-abcd-1234-efgh", "Maven",
                "org.springframework.boot:spring-boot-starter", "4.0.0", "4.0.2", "HIGH");
        var ghAdvisory = new SecurityAdvisory(
                "GHSA-abcd-1234-efgh",
                "Spring Boot RCE",
                "HIGH",
                LocalDateTime.of(2026, 12, 1, 10, 0),
                List.of("maven"),
                "https://github.com/advisories/GHSA-abcd-1234-efgh",
                List.of("org.springframework.boot:spring-boot-starter"));

        var profile = new DependencyProfile(
                List.of(new DependencyCoordinate("org.springframework.boot", "spring-boot-starter",
                        "4.0.0", "configuration")),
                false, List.of(), List.of(), List.of());

        var service = new StackSecurityRadarService(p -> List.of(osvMatch));
        List<StackVulnerability> result = service.scan(profile, List.of(ghAdvisory));

        assertThat(result).singleElement().satisfies(v -> {
            assertThat(v.id()).isEqualTo("GHSA-abcd-1234-efgh");
            assertThat(v.fixedVersion()).isEqualTo("4.0.2");
        });
    }

    @Test
    void sortsBySeverityCriticalThenHighThenModerateThenLow() {
        var low = vuln("CVE-1", "PyPI", "langchain", "0.3.0", "0.3.1", "LOW");
        var critical = vuln("CVE-2", "Maven", "a:b", "1.0", "1.1", "CRITICAL");
        var moderate = vuln("CVE-3", "Docker", "ollama", "0.5.0", "0.5.1", "MODERATE");
        var high = vuln("CVE-4", "PyPI", "pydantic", "2.0", "2.1", "HIGH");

        var profile = new DependencyProfile(
                List.of(new DependencyCoordinate("a", "b", "1.0", "configuration")),
                false, List.of(),
                List.of(new StackComponent("PyPI", "langchain", "0.3.0"),
                        new StackComponent("PyPI", "pydantic", "2.0")),
                List.of(new StackComponent("Docker", "ollama", "0.5.0")));

        var service = new StackSecurityRadarService(p -> List.of(low, moderate, high, critical));
        List<StackVulnerability> result = service.scan(profile, List.of());

        assertThat(result).extracting(StackVulnerability::severity)
                .containsExactly("CRITICAL", "HIGH", "MODERATE", "LOW");
    }

    @Test
    void includesGithubAdvisoriesMatchingPypiAndInfraComponents() {
        var profile = new DependencyProfile(
                List.of(), false, List.of(),
                List.of(new StackComponent("PyPI", "langchain", "0.3.0")),
                List.of(new StackComponent("Docker", "vllm", "0.6.0")));

        var pypiAdvisory = new SecurityAdvisory(
                "GHSA-py-1", "LangChain prompt injection", "CRITICAL",
                LocalDateTime.of(2026, 12, 2, 12, 0),
                List.of("pip"), "https://github.com/advisories/GHSA-py-1",
                List.of("langchain"));
        var unrelated = new SecurityAdvisory(
                "GHSA-other", "Unrelated package", "CRITICAL",
                LocalDateTime.of(2026, 12, 2, 12, 0),
                List.of("npm"), "https://github.com/advisories/GHSA-other",
                List.of("lodash"));

        VulnerabilityRadarPort emptyOsv = p -> List.of();
        var service = new StackSecurityRadarService(emptyOsv);
        List<StackVulnerability> result = service.scan(profile, List.of(pypiAdvisory, unrelated));

        assertThat(result).singleElement().satisfies(v -> {
            assertThat(v.id()).isEqualTo("GHSA-py-1");
            assertThat(v.packageName()).isEqualTo("langchain");
            assertThat(v.currentVersion()).isEqualTo("0.3.0");
            assertThat(v.ecosystem()).isEqualTo("PyPI");
        });
    }

    private static StackVulnerability vuln(String id, String eco, String pkg,
                                           String current, String fixed, String severity) {
        return new StackVulnerability(id, eco, pkg, current, fixed, severity,
                "Summary for " + id, "https://osv.dev/vulnerability/" + id);
    }
}
