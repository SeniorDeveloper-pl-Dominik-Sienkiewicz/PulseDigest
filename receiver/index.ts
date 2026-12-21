// F6 — the feedback receiver: the one piece of the loop that cannot live in the batch.
//
// PulseDigest never serves HTTP (ADR-0002, ADR-0006): it is a single-shot process that exits. But a
// 👍 in an email arrives hours later, as a GET from whatever client the reader opened the mail in, so
// something has to be listening. That something is this function, deployed to Supabase Edge
// Functions, and until 2026-10-19 its source was nowhere — the loop's only untracked component.
//
// Deploy:
//   supabase functions deploy feedback --no-verify-jwt
//   supabase secrets set FEEDBACK_SIGNING_SECRET=<the same value the digest signs with>
//
// --no-verify-jwt is required and is not a shortcut: the caller is a mail client following a link,
// which carries no Supabase JWT. What authenticates the request is the HMAC in `sig`, below, so the
// function fails closed: without FEEDBACK_SIGNING_SECRET it refuses every vote with a 503.
//
// See receiver/README.md for the contract and for what is verified where.

import { createClient } from "npm:@supabase/supabase-js@2.118.0";

import { createFeedbackHandler } from "./handler.ts";

const supabase = createClient(
  Deno.env.get("SUPABASE_URL")!,
  // Service role: this function writes a row for an unauthenticated reader, which no anon key may do.
  // It is never exposed to the client — the reader's browser only ever sees the HTML at the bottom.
  Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
);

const signingSecret = Deno.env.get("FEEDBACK_SIGNING_SECRET") ?? "";

Deno.serve(createFeedbackHandler({
  signingSecret,
  insert: async (row) =>
    await supabase.from("feedback").insert(row)
      .abortSignal(AbortSignal.timeout(10_000)),
  report: (event) => {
    const line = JSON.stringify(event);
    if (event.status >= 500) {
      console.error(line);
    } else if (event.status >= 400) {
      console.warn(line);
    } else {
      console.info(line);
    }
  },
}));
