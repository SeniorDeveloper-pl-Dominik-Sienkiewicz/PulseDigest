package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DependencyCoordinate;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DependencyProfile;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SecurityAdvisory;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.StackComponent;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.StackVulnerability;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.VulnerabilityRadarPort;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Combines deterministic OSV.dev vulnerability lookups with matched GitHub Security Advisories
 * across the reader's full stack (Maven, PyPI, infra).
 *
 * <p>Operates outside LLM scoring and prompt item caps so real vulnerabilities in the reader's
 * declared dependencies always reach the edition.
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class StackSecurityRadarService {

    private final VulnerabilityRadarPort vulnerabilityRadarPort;

    public List<StackVulnerability> scan(DependencyProfile profile, List<SecurityAdvisory> advisories) {
        if (profile == null || profile.isEmpty()) {
            return List.of();
        }
        Map<String, StackComponent> stackByName = indexStack(profile);
        Map<String, StackVulnerability> merged = new LinkedHashMap<>();

        for (StackVulnerability osv : vulnerabilityRadarPort.findVulnerabilities(profile)) {
            String key = normalizeId(osv.id());
            if (!key.isBlank()) {
                merged.put(key, osv);
            }
        }

        if (advisories != null) {
            for (SecurityAdvisory advisory : advisories) {
                String id = normalizeId(advisory.ghsaId());
                if (id.isBlank()) {
                    continue;
                }
                StackComponent matched = findMatchingComponent(advisory, stackByName);
                if (matched == null) {
                    continue;
                }
                StackVulnerability candidate = new StackVulnerability(
                        advisory.ghsaId(),
                        matched.ecosystem(),
                        matched.name(),
                        matched.version(),
                        "",
                        advisory.severity(),
                        advisory.summary(),
                        advisory.url());
                merged.merge(id, candidate, (existing, incoming) ->
                        existing.hasFix() || !incoming.hasFix() ? existing : incoming);
            }
        }

        List<StackVulnerability> sorted = merged.values().stream()
                .sorted(Comparator.comparingInt(StackVulnerability::severityRank)
                        .thenComparing(StackVulnerability::packageName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(StackVulnerability::id))
                .toList();
        log.info("stack-security-radar total={} critical={} high={}",
                sorted.size(),
                sorted.stream().filter(v -> "CRITICAL".equals(v.severity())).count(),
                sorted.stream().filter(v -> "HIGH".equals(v.severity())).count());
        return sorted;
    }

    private static Map<String, StackComponent> indexStack(DependencyProfile profile) {
        Map<String, StackComponent> index = new LinkedHashMap<>();
        for (DependencyCoordinate coord : profile.coordinates()) {
            if (coord.isComplete()) {
                index.putIfAbsent(coord.key().toLowerCase(Locale.ROOT),
                        new StackComponent("Maven", coord.key(), coord.pinnedVersion()));
            }
        }
        for (StackComponent pkg : profile.pypiPackages()) {
            if (pkg.isComplete()) {
                index.putIfAbsent(pkg.name().toLowerCase(Locale.ROOT), pkg);
            }
        }
        for (StackComponent infra : profile.infraComponents()) {
            if (infra.isComplete()) {
                index.putIfAbsent(infra.name().toLowerCase(Locale.ROOT), infra);
            }
        }
        return index;
    }

    private static StackComponent findMatchingComponent(SecurityAdvisory advisory,
                                                        Map<String, StackComponent> stackByName) {
        for (String affected : advisory.affectedPackages()) {
            if (affected == null || affected.isBlank()) {
                continue;
            }
            StackComponent component = stackByName.get(affected.strip().toLowerCase(Locale.ROOT));
            if (component != null) {
                return component;
            }
        }
        return null;
    }

    private static String normalizeId(String id) {
        return id != null ? id.strip().toUpperCase(Locale.ROOT) : "";
    }
}
