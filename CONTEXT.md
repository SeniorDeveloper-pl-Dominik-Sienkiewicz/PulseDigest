# CONTEXT.md — PulseDigest

PulseDigest is a headless Java batch (no web server, no messaging) that collects tech news, scores it with an LLM and
mails a Polish digest. It persists reports in Supabase (Postgres) and runs on a schedule in GitHub Actions.

## Read before changing

| Before you change | Read |
|---|---|
| Production Java: placement, naming, `Result`, errors, domain, Lombok, concurrency | [docs/agents/architecture.md](docs/agents/architecture.md) |
| Tests, ArchUnit rules, Checkstyle, coverage, CI gates, shell scripts, workflows | [docs/agents/testing.md](docs/agents/testing.md) |
| Anything visible to a user or operator (README and docs checklist) | [docs/agents/documentation.md](docs/agents/documentation.md) |
| An architectural decision | [docs/adr/README.md](docs/adr/README.md) |
| Run modes, local setup, migrations, secrets, the GitHub Actions workflows | [docs/running-locally.md](docs/running-locally.md) |
| A configuration key | [docs/configuration.md](docs/configuration.md) |

## Stack

Java 27 through the Gradle toolchain (no vendor pinned, Oracle JDK in CI, no `--enable-preview`), Spring Boot 4.2,
Gradle 9 (Kotlin DSL), virtual threads, `JdbcClient` with `JSONB` payloads and Flyway migrations. Exact versions are in
`build.gradle.kts`; a short overview is in [Tech stack](docs/running-locally.md#tech-stack).

## Commands

```bash
./gradlew compileJava                              # compile only, fast feedback
./gradlew test --tests '*ArchitectureRulesTest'    # one targeted test class
./gradlew test                                     # unit and integration tests (*IT needs Docker)
./gradlew check                                    # Checkstyle + tests + ArchUnit + JaCoCo coverage gate
./gradlew clean build                              # full build with all checks
./gradlew bootJar                                  # production JAR
./gradlew bootRun                                  # real run: OpenAI + Resend + Supabase
```

`./gradlew pitest` (mutation testing) is informational and run on purpose, never a gate. For `receiver/` and
`watchdog/` (Deno Edge Functions) the commands are in the `receiver` job of `.github/workflows/digest.yml`.

To start the app offline and check the rendered pages, follow [run-app](.claude/skills/run-app/SKILL.md).

Run modes without a full run ([details](docs/running-locally.md#on-demand-commands)):

```bash
java -jar build/libs/app.jar --dry-run --spring.profiles.active=dry-run   # no credentials, committed edition
java -jar build/libs/app.jar --spring.profiles.active=preview             # real sources, no mail, no database
```

## Layout

Java sources are under `src/main/java/pl/seniordeveloper/pulsedigest/`.

| Path | Holds |
|---|---|
| `…/DigestRunner.java` | CLI dispatch of every run mode and the exit code |
| `…/modules/market_intel/` | The business module: `domain/`, `application/`, `infrastructure/` |
| `…/shared/` | `Result`, base error, async qualifiers, configuration properties, HTTP, metrics |
| `…/migration/` | `FlywayMigrate`, the entry point of `./gradlew flywayMigrate` |
| `src/main/resources/db/migration/` | Flyway migrations |
| `src/test/java/` | Unit tests, `*IT` integration tests, ArchUnit and structural gates |
| `receiver/`, `watchdog/` | Deno Edge Functions: feedback receiver and the missed-run watchdog |
| `config/checkstyle/` | Checkstyle rules and suppressions |
| `scripts/` | CI gates and operator scripts |
| `docs/` | Maintained documentation; `docs/concepts/` is local |

## Rules that break things when ignored

| Rule | Guard |
|---|---|
| `domain/` has no Spring or `jakarta.annotation`; of Jackson only the schema annotations | `ArchitectureRulesTest` |
| Dependencies point `domain` <- `application` <- `infrastructure`; `application/` never imports configuration properties | `ArchitectureRulesTest` |
| Every use case `DigestRunner` dispatches returns `Result<T, E>` | `ArchitectureRulesTest` |
| No WebFlux or Reactor; use blocking I/O on virtual threads | `ArchitectureRulesTest` |
| No Lombok `@Data`, `@UtilityClass`, `@SneakyThrows`; no wildcard imports | Checkstyle |
| Every `@ConfigurationProperties`/`@Value` key is in `docs/configuration.md`, and the reverse | `ConfigurationDocsTest` |
| English for code, comments, logs and exception messages; Polish for the product ([ADR-0001](docs/adr/0001-polish-as-the-product-language.md)) | `CommentLanguageTest` (comments only) |
| The `Run digest` step keeps `shell: bash`; without `pipefail` a failed run stays green | `DigestWorkflowTest` |
| A tracked file may name an ignored path (`docs/concepts/`, `.maister/`) but never link to it | `scripts/check-markdown-links.sh` |
| A local `bootRun` uses the same Supabase database as GitHub Actions: it writes production data and sends real mail | none |
| `preview` sends nothing because of bean wiring (`PreviewConfig` `@Primary` no-ops), not YAML values, which environment variables outrank; keep it that way | `PreviewProfileIT` |
| Every new table in `public` enables row-level security with no policies, like `V6__enable_row_level_security.sql`: the tables are server-only and Supabase exposes `public` to clients | none |
| Tests use an isolated Testcontainers Postgres, never the production Supabase | none |
| `.env` is never committed; `.env.pass` holds only `pass://` references, never values | secret scan in CI |

Local setup uses `.env` (copied from `.env.example`, loaded by `spring-dotenv` on `bootRun`) or Proton Pass through
`./run.sh --pass`; see [Local setup](docs/running-locally.md#local-setup). In GitHub Actions the same variables come
from repository secrets in `digest.yml`.

Keep new proposals, plans, audits and exploratory notes in `docs/concepts/`, which Git ignores. Maintained technical
documentation and accepted architecture decisions stay tracked elsewhere under `docs/`.

## Commits and merges

Commit subjects follow Conventional Commits: `type(scope): lowercase imperative description`.

A merge commit never repeats the subject of one of its parents, or one change shows twice in `git log --oneline`. In
order of preference: squash merge; a merge with its own subject (`merge: feedback loop (#24)`); fast-forward when the
branch is a single commit. `scripts/check-merge-subjects.sh` fails the CI `check` job otherwise; duplicates already on
the published `main` are listed in its `KNOWN_DUPLICATES`.

## Before a hand-off

CI's `check` job runs, in order:

```bash
./scripts/check-merge-subjects.sh
./scripts/check-markdown-links.sh
git ls-files -z '*.sh' | xargs -0 -r shellcheck
actionlint
./scripts/mobile-snapshot.sh   # needs Docker
./gradlew check
```

It does not cover the Edge Functions (`receiver` job), the secret scan, SonarCloud or the other workflow jobs. Without
the rendered snapshot the mobile rendering test is skipped, not failed.

For a change to rendering, the archive, a migration, wiring or dependencies, also follow
[run-app](.claude/skills/run-app/SKILL.md). Commit locally and report that the work is ready; push only when the
owner asks to finish.
