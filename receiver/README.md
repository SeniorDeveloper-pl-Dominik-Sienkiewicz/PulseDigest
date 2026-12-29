# The feedback receiver

**This is the source of the function that records 👍/👎/zapisz clicks. It is not proof of what is
deployed.** It was committed on 2026-10-19 (F6) from the contract the repository already pinned;
the deployed function predates it. Deploy this version only after reviewing both source files. From the existing Supabase deployment
checkout, copy `receiver/index.ts` and `receiver/handler.ts` together into
`supabase/functions/feedback/` and deploy that directory with the Supabase CLI:

```bash
supabase functions deploy feedback --no-verify-jwt
```

Configure `FEEDBACK_SIGNING_SECRET` in the deployment's secret manager with the same value the
digest signs with. Never pass the real value in the command line or commit it.

## Why it is not in the batch

PulseDigest is a single-shot process that exits ([ADR-0002](https://github.com/SeniorDeveloper-pl-Dominik-Sienkiewicz/PulseDigest/blob/52c8bcb9f6ccfce754c6e643f3f62475b731e4d5/docs/adr/0002-hexagonal-architecture.md),
[ADR-0006](https://github.com/SeniorDeveloper-pl-Dominik-Sienkiewicz/PulseDigest/blob/52c8bcb9f6ccfce754c6e643f3f62475b731e4d5/docs/adr/0006-virtual-threads-over-reactive.md)): fetch, synthesise, send, done. A 👍
arrives hours later, from whatever client the reader opened the mail in. Nothing in the batch is
listening, and making it listen would mean a web server running all week to serve a few clicks — the
project's largest architectural change in exchange for its smallest feature. So the batch writes the
links and something else answers them.

That "something else" being absent from the repository was the whole of F6: the loop had a component
nobody could read, test or redeploy from source.

## The contract

```
GET ?url=<item url>&vote=up|down|save&source=<source>&category=<category>&edition=<YYYY-MM-DD>&sig=<HMAC>
```

| Obligation | Why it is the receiver's and not the batch's |
|---|---|
| **Uppercase the vote** | The mail emits `vote=up`; the column is `CHECK (vote IN ('UP','DOWN','SAVE'))` and both reading queries match on the uppercase form. Skip this one call and every vote is either rejected by the constraint or silently uncounted. `FeedbackVoteContractIT` exists because this obligation was once written nowhere. |
| **Verify `sig`, and fail closed without a secret** | Without `FEEDBACK_SIGNING_SECRET` every request gets a 503 and nothing is written; a missing or wrong `sig` gets a 400. HMAC-SHA256 over `url\|vote\|source\|category\|edition`, URL-safe Base64 without padding, compared in constant time. The vote is lowercased before signing, because that is the form the link carries. |
| **Treat a unique violation as success** | The partial unique index on `(item_url, edition)` is what stops a mail scanner that prefetches all three links from writing three rows. First vote wins; a duplicate is not an error the reader should see. |
| **Answer with a page** | The caller is a person who clicked a link in an email, not an API client. |
| **Never expose the service-role key** | The row is written for an unauthenticated reader, which no anon key may do. The reader's browser only ever receives the HTML. |

`--no-verify-jwt` is required: a mail client carries no Supabase JWT. The HMAC is what authenticates
the request, which is why the signing secret matters more here than anywhere else in the system.

## What a GET with a side effect buys and costs

Email cannot POST. A link is the only thing a reader can click, so the write happens on a GET, and
that is a real cost: anything that follows the link writes a row. Two things make it survivable —
the `edition` parameter with the partial unique index (a prefetch cannot amplify a vote, and cannot
cast a second one later), and the HMAC (a link cannot be forged or re-aimed at another item). What is
*not* defended is a scanner that follows the link exactly once and thereby casts a vote the reader
never cast. That is recorded in [docs/security.md](../docs/security.md) rather than hidden here.

## Operational visibility

Every completed request emits a single structured `feedback_request` event containing `requestId`,
`status`, `outcome` and `durationMs`. The database insert has a 10-second timeout. The response and
logs never contain the signed link, URL, source, category, raw database error or credentials.

| Outcome | HTTP status | Meaning |
|---|---:|---|
| `RECORDED` | 200 | The database accepted a row. |
| `DUPLICATE` | 200 | The first vote still stands; the reader sees the confirmation page. |
| `INVALID_LINK` | 400 | A required link field is missing or the vote is unrecognized. |
| `SIGNATURE_REJECTED` | 400 | The configured HMAC did not match; the same generic page is returned. |
| `SIGNING_NOT_CONFIGURED` | 503 | `FEEDBACK_SIGNING_SECRET` is not set or blank, so no vote can be verified or recorded. |
| `INSERT_FAILED` | 500 | The insert failed or threw, including a timeout, without exposing database details. |

Use the deployed function's Logs view to examine counts by `outcome`, failures, and individual
request IDs. A zero-vote batch aggregate and receiver event counts are complementary evidence. An
absence of receiver events alone cannot distinguish an idle reader from an unreachable deployment.

## Tests

```bash
deno fmt --check receiver/*.ts
deno lint receiver/*.ts
deno cache --frozen --lock=deno.lock receiver/index.ts
deno check --frozen --lock=deno.lock receiver/index.ts
deno test --frozen --lock=deno.lock receiver/index_test.ts
```

The Deno tests exercise `handler.ts` directly with in-process fake inserts; no environment,
network, database or credentials are granted at runtime. The `Edge Functions` CI job runs these
checks separately from Gradle. `FeedbackReceiverContractTest` also computes the shared HMAC vector
with the Java production signer, checks that the receiver tests pin the same vector, and checks the
canonical field order in `handler.ts`. `FeedbackVoteContractIT` remains the Java/Postgres side of
the vote-normalization contract. Neither confirms the deployed revision; that requires an owner-run
deployment verification.
