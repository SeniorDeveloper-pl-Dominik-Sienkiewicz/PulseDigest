package pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A non-Maven component of the reader's stack (e.g. PyPI package or infrastructure runtime).
 *
 * @param ecosystem OSV ecosystem identifier, e.g. {@code PyPI}, {@code Docker}, {@code Kubernetes}
 * @param name      package or component name, e.g. {@code langchain}, {@code postgresql}
 * @param version   pinned version string, or blank if unpinned
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record StackComponent(String ecosystem, String name, String version) {

    public StackComponent {
        ecosystem = ecosystem != null ? ecosystem.strip() : "";
        name = name != null ? name.strip() : "";
        version = version != null ? version.strip() : "";
    }

    /** Whether a concrete version is pinned and safe to query against OSV.dev. */
    @JsonIgnore
    public boolean hasPinnedVersion() {
        return !version.isBlank();
    }

    /** Whether both ecosystem and component name are present. */
    @JsonIgnore
    public boolean isComplete() {
        return !ecosystem.isBlank() && !name.isBlank();
    }
}
