---
name: run-app
description: Build PulseDigest and run it offline - render the sample edition and rebuild the archive from a throwaway database, then read the pages. Use before handing off a change to rendering, the archive, a migration, wiring or dependencies, and when asked to run, start, open or screenshot the digest.
---

# Run PulseDigest and look at what it renders

PulseDigest is a batch with no server: "the app works" means it boots, writes the pages and exits 0. This run needs
JDK 27 and Docker, no secret, no mail, no model call. Run every command from the root of your worktree.

## Keep it harmless

- Run only `--dry-run` and `--publish-archive`, always with `--spring.profiles.active=dry-run`.
- Never run `./run.sh`, `./gradlew bootRun` or the jar without a mode flag: that is a real edition (paid model, mail,
  production database). `preview` and `--replay-prompt` pay for a model call, `--retrospective` sends mail.
- Start the jar with `env -i`: an exported key or database URL outranks the profile's fake values.

## 1. Start

```bash
./gradlew --no-daemon -q bootJar
mktemp -d "${TMPDIR:-/tmp}/pulsedigest-run.XXXXXX"
```

`<work>` is the directory just printed. The jar runs from there, so its output stays out of the worktree.

## 2. Smoke check

```bash
jar=$PWD/build/libs/app.jar && cd <work> && env -i PATH=/usr/bin:/bin "$(/usr/libexec/java_home -v 27)/bin/java" \
  -jar "$jar" --dry-run --spring.profiles.active=dry-run
```

Expect exit 0, `Dry run: 20 items, 20 signals, no network, no credentials`, `Rendered edition written to`
`<work>/build/digest.html` and `=== Dry run complete: nothing was fetched, nothing was sent ===`. The `HV000271`
warnings are there without any change.

## 3. Database: migrations and the archive

Needed for a change to a migration, the persistence adapters or the archive. If port 55441 is taken, choose another
port and container name.

```bash
docker run -d --rm --name pulsedigest-verify-db -e POSTGRES_DB=app -e POSTGRES_USER=app -e POSTGRES_PASSWORD=app \
  -p 127.0.0.1:55441:5432 postgres:16-alpine
until docker exec pulsedigest-verify-db pg_isready -h 127.0.0.1 -U app; do sleep 1; done
FLYWAY_URL=jdbc:postgresql://127.0.0.1:55441/app FLYWAY_USER=app FLYWAY_PASSWORD=app ./gradlew --no-daemon flywayMigrate
```

Expect `migration(s) applied` and `BUILD SUCCESSFUL`. Seed one edition from the synthetic sample (its `signals`
refer to items by URL, so they are left out):

```bash
docker cp src/main/resources/samples/edition.json pulsedigest-verify-db:/tmp/edition.json
docker exec pulsedigest-verify-db psql -U app -d app -c "insert into reports select 'verify-sample', now(),
  jsonb_build_object('report', (pg_read_file('/tmp/edition.json')::jsonb->'report') - 'signals')"
jar=$PWD/build/libs/app.jar && cd <work> && env -i PATH=/usr/bin:/bin \
  SPRING_DATASOURCE_URL=jdbc:postgresql://127.0.0.1:55441/app SPRING_DATASOURCE_USERNAME=app \
  SPRING_DATASOURCE_PASSWORD=app "$(/usr/libexec/java_home -v 27)/bin/java" \
  -jar "$jar" --publish-archive --spring.profiles.active=dry-run
```

Expect `INSERT 0 1`, then `(1 edition page(s) + index, search, feed)` and `=== Archive rebuilt: 1 edition(s) ===`. It
only writes files under `<work>/build/archive`; publishing to Pages is the workflow's step.

## 4. Look at the change

As a background task, then open the pages in a browser tool, read their text and the console errors:

```bash
python3 -I -m http.server 18110 --bind 127.0.0.1 --directory <work>/build
```

- `http://127.0.0.1:18110/digest.html` - title `PulseDigest <today>`, header `📡 PulseDigest`, critical trends first.
- `http://127.0.0.1:18110/archive/index.html` - `Archiwum · 1 wydanie` and `20 pozycji` (after section 3).

The product is Polish. A live source, the model, mail and `receiver/` or `watchdog/` are not covered by this run.

## 5. Stop and clean up

Stop the web server task you started, run `docker stop pulsedigest-verify-db` and delete your `<work>` directory.

## 6. Report

Name the commit, the modes you ran, the pages you opened and what you saw, and what this run did not cover. When a
run exits non-zero, its first error is the finding: do not report the change as done.

If a command here no longer works, correct this file in the same change.
