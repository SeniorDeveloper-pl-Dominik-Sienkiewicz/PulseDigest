# Running and shipping it

This guide covers a first local run and the links needed to operate the public repository.
The [archived operating guide](https://github.com/SeniorDeveloper-pl-Dominik-Sienkiewicz/PulseDigest/blob/328faa60c2eb5d24c07c9059921dc1e14eaf57fe/docs/running-locally.md) contains the detailed migration, replay, diagnostics and CI procedures.

## Tech stack

PulseDigest uses JDK 27, Spring Boot and Gradle. Reports are stored in Supabase Postgres and the
schema is managed with Flyway. The feedback receiver and independent watchdog run on Deno.
See [the Gradle build](../build.gradle.kts) for pinned JVM versions and
[the configuration reference](configuration.md) for runtime settings.

## Local setup

Start with the dry run below to render an example without credentials. For a live run with a local
environment file, copy [`.env.example`](../.env.example) to `.env` if it does not exist. Fill in the
required settings for your environment and leave the file untracked. Then run:

```bash
./run.sh
```

A live run can write to Postgres and send email. Check the target database and recipient before starting it.
Follow the [Flyway migration procedure](https://github.com/SeniorDeveloper-pl-Dominik-Sienkiewicz/PulseDigest/blob/328faa60c2eb5d24c07c9059921dc1e14eaf57fe/docs/running-locally.md#database-migrations-flyway) before running against a database that needs a schema update.

### Credentials from Proton Pass

If `run.sh` reports that `pass-cli` is missing, install it with Homebrew:

```bash
brew install protonpass/tap/pass-cli
```

Sign in to [Proton Pass CLI](https://protonpass.github.io/pass-cli/) with access to the items referenced
by [`.env.pass`](../.env.pass). Then run `./run.sh --pass` from the repository root. The CLI needs a
paid Proton plan. On an expired session, sign in again before retrying. To use a local file instead,
follow [Local setup](#local-setup).

## On-demand commands

From the repository root, build the executable JAR and render the committed sample edition:

```bash
./gradlew bootJar
java -jar build/libs/app.jar --dry-run --spring.profiles.active=dry-run
```

The dry run needs no credentials or network. Open the output at `build/digest.html`.

### The preview profile

To render a live preview, supply `OPENAI_API_KEY` in the environment and run:

```bash
java -jar build/libs/app.jar --spring.profiles.active=preview
```

Preview fetches news and can incur model costs. It writes the HTML locally. The preview profile
uses no-op mail and persistence adapters. See the [archived replay guide](https://github.com/SeniorDeveloper-pl-Dominik-Sienkiewicz/PulseDigest/blob/328faa60c2eb5d24c07c9059921dc1e14eaf57fe/docs/running-locally.md#replaying-a-past-edition) for operations using saved editions.

## GitHub Actions

The [digest workflow](../.github/workflows/digest.yml) owns scheduled and manually dispatched production
runs. It applies database migrations in a separate step. If email delivery itself fails, GitHub Actions
failure notifications are the backstop. The [GitHub watchdog](../.github/workflows/watchdog.yml) detects
late reports. See the [independent watchdog guide](../watchdog/README.md) for coverage when GitHub scheduling fails.

### Secrets and variables

Scheduled digest secrets include `OPENAI_API_KEY`, `RESEND_API_KEY`, `DIGEST_FROM_EMAIL`,
`DIGEST_TO_EMAIL`, `SUPABASE_DB_URL`, `SUPABASE_DB_USERNAME` and `SUPABASE_DB_PASSWORD`.
`FEEDBACK_RECEIVER_URL` is a repository variable. Use the
[read-only secret check](../scripts/gh-secrets-check.sh) for the complete current set derived from the workflows.
