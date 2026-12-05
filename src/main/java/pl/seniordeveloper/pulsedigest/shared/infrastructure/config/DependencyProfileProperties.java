package pl.seniordeveloper.pulsedigest.shared.infrastructure.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * The reader's own stack: where to find it, and what to assume when it cannot be found.
 *
 * <p>{@code projectPaths} is empty by default and must stay that way in this repository. Those paths
 * point at the reader's other checkouts, which exist on their machine and not in CI, so a non-empty
 * default would make the scheduled digest depend on directories it will never see. With no readable
 * path the run falls back to {@code coordinates} and says which list it used (N07).
 *
 * @param enabled      whether the release radar, stack matching and vulnerability radar run
 * @param projectPaths directories or build files to scan, e.g. {@code ~/Dev/my-api}
 * @param coordinates  declared Maven fallback, as {@code group:artifact:version} (version optional)
 * @param pypi         declared Python packages, as {@code package==version} or bare {@code package}
 * @param infra        declared infrastructure components with ecosystem and optional version
 */
@ConfigurationProperties(prefix = "report.dependency-profile")
@Validated
public record DependencyProfileProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue List<String> projectPaths,
        @DefaultValue List<String> coordinates,
        @DefaultValue List<String> pypi,
        @Valid @DefaultValue List<InfraComponent> infra
) {

    @ConstructorBinding
    public DependencyProfileProperties {
        projectPaths = projectPaths != null ? List.copyOf(projectPaths) : List.of();
        coordinates = coordinates != null ? List.copyOf(coordinates) : List.of();
        pypi = pypi != null ? List.copyOf(pypi) : List.of();
        infra = infra != null ? List.copyOf(infra) : List.of();
    }

    public DependencyProfileProperties(boolean enabled, List<String> projectPaths, List<String> coordinates) {
        this(enabled, projectPaths, coordinates, List.of(), List.of());
    }

    public record InfraComponent(
            @NotBlank String name,
            @NotBlank String ecosystem,
            String version
    ) {
    }
}
