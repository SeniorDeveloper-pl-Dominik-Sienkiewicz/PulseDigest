# Tests and quality gates

Read before changing tests, gates, shell scripts or workflows.

## Test style

Test classes are package-private, live in the package of the class under test and split by aspect as
`{Class}{Aspect}Test` before reaching 500 lines. Method names are camelCase behaviour sentences
(`keepsTheOldProfileWhenTheDistillerFails`): no `should` prefix, no `@DisplayName`, no `@Nested`. Assertions use AssertJ
only.

## Unit tests (`{Component}Test`)

- Test domain logic and application services in isolation, with no Spring context. Construct the class under test with
  `new`, replace ports with hand-written stubs, pass `Runnable::run` as the executor. Mockito only through static
  `mock()`, `when()` and `verify()`.
- Build data with the shared factories (`testing/TestModels`, `ResearchResults`) or private static factories in the
  test, never in a shape the pipeline cannot produce. Instancio is for bulk or serialization round-trip tests.

```java
Signal signal = TestModels.signal(item, SignalRank.STRONG, 100, List.of(SourceDomain.CODE));
```

## Integration tests (`{Component}IT`)

- HTTP adapters: no Spring context. A `WireMockServer` on a dynamic port per test, the adapter built from its
  properties record, its private `RestClient` field replaced with one pointing at WireMock, inline text-block stubs.
- Persistence: a Testcontainers `PostgreSQLContainer` and `JdbcClient` over the test's own `HikariDataSource`, with the
  schema created by the production Flyway migrations (`TestSchema`). Never the production Supabase.
- Context boot: `PulseDigestContextIT` loads the full production context on a Testcontainers Postgres with
  `@ServiceConnection` and dummies for the four `@NotBlank` values; `PreviewProfileIT` boots the `preview` profile.
  `@SpringBootTest` does invoke `ApplicationRunner`, so both replace `DigestRunner` with `@MockitoBean`; otherwise its
  `System.exit` kills the JVM in the middle of the suite.

## Architecture tests (ArchUnit)

`ArchitectureRulesTest` enforces:

1. `domain/` is free of Spring.
2. `domain/` does not depend on the outer layers.
3. `application/` does not depend on module infrastructure.
4. `application/` does not depend on infrastructure configuration.
5. The reactive stack is not used.
6. Use-case `handle` methods return `Result`.
7. Domain may use Jackson schema annotations (`com.fasterxml.jackson.annotation`) only, never Jackson runtime APIs.
   This rule checks production code, so serialization tests can use mappers.
8. The `DigestRunner` dispatch boundary returns `Result`, except the two replay diagnostics.

A rule whose selector stops matching must fail ("failed to check any classes"), not pass vacuously. Trust a new test or
gate only after it has been seen failing on purpose.

## Quality tools

| Tool | Purpose | Command |
|---|---|---|
| Checkstyle 10.21.2 | Style | `./gradlew check` |
| JaCoCo | Coverage, 80% minimum | `./gradlew check` |
| ArchUnit | Architecture | runs with `./gradlew test` |
| PIT | Mutation testing, informational, never a gate | `./gradlew pitest` |
| Weakened tests | Warns about tests a PR removes, changes or disables | `test-weakening.yml` in CI |

Checkstyle limits:

- 500 lines per file, 140 characters per line, one top-level class per file.
- No star imports, no unused imports.
- Javadoc is enforced on public interfaces and annotation types. It is expected on public classes and records that carry
  a decision, explaining the why and citing the finding ID or ADR.
- No `@Data`, `@UtilityClass` or `@SneakyThrows` (`RegexpSinglelineJava`; see
  [Lombok](architecture.md#lombok)).

JaCoCo exclusions: `*Application`, `*Bootstrap`, `*Command`, `*Config`, `*Dto`, `*Error`, `*Properties`, `*Query`,
`*View`, `DigestRunner`, `FlywayMigrate`, `shared/error/*`, and every record and enum (detected from source). Sonar
mirrors the list in `build.gradle.kts`, so change both together.

## Structural gates

They run in CI and locally.

- `ConfigurationDocsTest`: every configuration key is documented in `docs/configuration.md` and every documented key
  exists. A family such as `report.<source>.*` may be documented once; a source documented nowhere fails.
- `CommentLanguageTest`: Polish in a Java comment fails the build. Log and exception messages are English too, though no
  test checks them.
- `DigestWorkflowTest`: the `Run digest` step keeps `shell: bash`, otherwise `tee` hides the application's exit code;
  the archive is deployed in a job after the upload, with one retry.
- `CiLogRedactionTest`: a stack trace in the public CI log carries no exception messages.
- `./scripts/check-markdown-links.sh`: relative links in tracked Markdown resolve against tracked files.
- `./scripts/check-merge-subjects.sh`: see [Commits and merges](../../CONTEXT.md#commits-and-merges).
- `git ls-files -z '*.sh' | xargs -0 -r shellcheck`: the scripts are gates themselves. Fix findings; suppress only with
  a stated reason.
- `actionlint` (`brew install actionlint`): workflow expressions, action inputs, cron and every `run:` block. Call it
  without arguments, so a new workflow is covered.
