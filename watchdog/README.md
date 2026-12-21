# Independent PulseDigest watchdog

This is the source and an owner-run schedule for a second watchdog hosted by Supabase instead of
GitHub. It covers the GitHub schedule or repository outage that can silence both the digest and
`.github/workflows/watchdog.yml`. It does not confirm the digest email was delivered: like the
GitHub watchdog, it checks `reports.generated_at`.

The function is not deployed or scheduled by this repository's CI. The two watchdogs share the same
Supabase database and Resend provider; an outage of those providers is a remaining shared failure
mode. Supabase scheduler/Edge logs are needed to distinguish a failed check from a missing check.

## Offline outage rehearsal

The two `outage` cases in `index_test.ts` simulate a database read failure during a mail
outage, a retry, UTC day rollover, database recovery and concurrent failed reads. Failures
retain their reason and separate request IDs. Attempts on one UTC date share the provider key.
Both calls still reach the simulated sender. Actual deduplication depends on the provider.
These tests need no secrets or outbound access and cannot detect a stopped scheduler.

## Behavior

Supabase Cron runs daily at 10:00 UTC and uses `pg_net` to POST to the protected `pulsedigest-watchdog`
Edge Function. It reads only the most recent report timestamp with a 10-second timeout. A timestamp
age of exactly 108 hours is healthy; any larger age is stale. No reports is a separate failure.
Unparseable or future timestamps and read errors are failures. The function attempts an alert through
Resend with a 10-second timeout. Retries for the same UTC date send the same message and use the same
`Idempotency-Key` (`pulsedigest-watchdog/YYYY-MM-DD`), so Resend can suppress duplicate alerts within
its 24-hour idempotency window. The alert deliberately sends a generic message, while the logs
identify the underlying reason. The GitHub watchdog remains in place and may send its own alert.

| Outcome | HTTP status | Meaning |
|---|---:|---|
| `HEALTHY` | 200 | Most recent timestamp is valid and at most 108h old. |
| `STALE`, `NO_REPORTS`, `READ_FAILED` | 503 | The check detected a problem and the provider accepted the alert. |
| `ALERT_FAILED` | 502 | The alert provider call failed; `alertReason` records the underlying outcome. |
| `UNAUTHORIZED`, `METHOD_REJECTED` | 401, 405 | No database read or email was attempted. |
| `MISCONFIGURED` | 503 | The dedicated token is missing or malformed. |

Responses and `watchdog_check` events include a generated request ID. The event also includes the
HTTP status, outcome and duration; no credential, report content, email address, or raw provider
error appears in it. The endpoint accepts POST only, authenticates a dedicated fixed-length bearer
token with a constant-time comparison before any database or email operation, and does not accept a
public key as authentication.

## Owner setup (separate from CI)

1. In the existing Supabase deployment checkout, copy `watchdog/index.ts`, `watchdog/handler.ts` and `watchdog/resend.ts`
   into `supabase/functions/pulsedigest-watchdog/`. In that project's `supabase/config.toml` set:

   ```toml
   [functions.pulsedigest-watchdog]
   verify_jwt = false
   ```

   This disables the JWT check for this function only. Its dedicated token is checked in the function
   before any read or send. Do not configure it as an unauthenticated service. Use the existing
   Supabase deployment's project-managed `SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY` on the server.
2. In the Supabase Dashboard secret manager, configure the function's `WATCHDOG_TOKEN` as a random
   32-byte value expressed as 64 lowercase hexadecimal characters. Configure `RESEND_API_KEY`,
   `DIGEST_FROM_EMAIL` and `DIGEST_TO_EMAIL` for its existing verified Resend sender/recipient.
   Store credentials in the dashboard or an approved secret manager; don't echo or commit them.
3. Deploy the function from that checkout: `supabase functions deploy pulsedigest-watchdog
   --no-verify-jwt`. Verify its revision and the single-function auth configuration. A request
   without the dedicated token must return 401 without reading or emailing.
4. In that same Supabase project enable Cron (`pg_cron`), `pg_net` and Vault, and confirm the cron
   timezone is UTC/GMT. Store the exact HTTPS project origin (a canonical `https://<project-ref>.supabase.co`
   without a path) in Vault under `pulsedigest_watchdog_project_url`, and the same dedicated token
   as `pulsedigest_watchdog_token`. Use a project role with permission to schedule jobs and access
   Vault. The setup SQL validates the origin and pins its host in the scheduled command. It fetches
   only the token from Vault at execution time. `pg_net` transiently queues the token in its HTTP
   request table; restrict queue access to trusted database roles. Never use a service-role key as
   this scheduling token.
5. The owner executes [`schedule.sql`](schedule.sql) in the SQL editor of that project. Verify
   `cron.job` for the one named `pulsedigest-independent-watchdog`, schedule `0 10 * * *`, and active
   flag, avoiding disclosure of the queued request headers. Check Cron job run history, `pg_net` HTTP
   response status and the Edge Function `watchdog_check` events after its first authorized run.
   The SQL is deliberately not a Flyway migration and never executes in the Java build.

The `pg_net` call allows 30 seconds for the two bounded external operations. Changing the Vault token
requires changing the function secret to match. For changing a project origin, verify the new project
explicitly and rerun the owner setup instead of allowing an existing job to follow a mutable URL.
To disable the independent job, an owner can use the dashboard or `cron.unschedule('pulsedigest-independent-watchdog')`.

References: [Scheduling Edge Functions](https://supabase.com/docs/guides/functions/schedule-functions),
[Securing Edge Functions](https://supabase.com/docs/guides/functions/auth),
[Resend idempotency keys](https://resend.com/blog/engineering-idempotency-keys).

## Local verification and CI

```bash
deno fmt --check watchdog/*.ts
deno lint watchdog/*.ts
deno cache --frozen --lock=deno.lock watchdog/index.ts
deno check --frozen --lock=deno.lock watchdog/index.ts
deno test --frozen --lock=deno.lock watchdog/index_test.ts
```

All handler tests use fake reads and mail sends with a fixed clock; no database, cron, Supabase
runtime, credentials, or external mail is used. The shared `Edge Functions` CI job runs the checks.
