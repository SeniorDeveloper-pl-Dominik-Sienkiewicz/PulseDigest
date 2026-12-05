package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.email;

import org.junit.jupiter.api.Test;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.StackVulnerability;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class StackSecurityRadarBuilderTest {

    @Test
    void rendersNothingWhenNoVulnerabilitiesFound() {
        assertThat(StackSecurityRadarBuilder.buildStackSecuritySection(List.of())).isEmpty();
        assertThat(StackSecurityRadarBuilder.buildStackSecuritySection(null)).isEmpty();
        assertThat(StackSecurityRadarBuilder.buildPlainTextSection(List.of())).isEmpty();
        assertThat(StackSecurityRadarBuilder.buildPlainTextSection(null)).isEmpty();
    }

    @Test
    void rendersVulnerabilitiesWithPackageVersionCveAndFixedVersion() {
        var vuln = new StackVulnerability(
                "CVE-2026-9999", "PyPI", "langchain", "0.3.0", "0.3.14",
                "CRITICAL", "Arbitrary file read in loader",
                "https://osv.dev/vulnerability/CVE-2026-9999");

        String html = StackSecurityRadarBuilder.buildStackSecuritySection(List.of(vuln));

        assertThat(html)
                .contains("Zagrożenia i łatki w Twoim stosie")
                .contains("<strong>CRITICAL</strong>")
                .contains("langchain@0.3.0")
                .contains("PyPI")
                .contains("CVE-2026-9999")
                .contains("0.3.14")
                .contains("https://osv.dev/vulnerability/CVE-2026-9999")
                .doesNotContain("<h3");
    }

    @Test
    void escapesHtmlInVulnerabilityFields() {
        var xss = new StackVulnerability(
                "<script>id</script>", "Maven", "a:<b>", "1.0", "1.1",
                "HIGH", "<img src=x>", "https://osv.dev/vulnerability/x");

        String html = StackSecurityRadarBuilder.buildStackSecuritySection(List.of(xss));

        assertThat(html)
                .doesNotContain("<script>")
                .doesNotContain("<img")
                .contains("&lt;script&gt;id&lt;/script&gt;")
                .contains("&lt;img src=x&gt;");
    }

    @Test
    void plainTextWrapsWithin78ColumnsExceptUrls() {
        var vuln = new StackVulnerability(
                "GHSA-1234-5678-9012", "Maven",
                "org.springframework.boot:spring-boot-starter-web",
                "4.0.0", "4.0.3", "HIGH",
                "Remote code execution vulnerability in request parameter binding under specific conditions",
                "https://github.com/advisories/GHSA-1234-5678-9012");

        String text = StackSecurityRadarBuilder.buildPlainTextSection(List.of(vuln));

        assertThat(text)
                .contains("ZAGROŻENIA I ŁATKI W TWOIM STOSIE")
                .contains("GHSA-1234-5678-9012")
                .contains("4.0.3");
        assertThat(text.lines().filter(line -> line.length() > 78 && !line.contains("http")).toList())
                .isEmpty();
    }
}
