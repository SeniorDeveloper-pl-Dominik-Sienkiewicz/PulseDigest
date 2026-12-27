// The production receiver handler is exercised locally with an in-process insert stub.
// FeedbackReceiverContractTest pins the same three constants with the Java production signer.
import {
  assert,
  assertEquals,
} from "https://deno.land/std@0.224.0/assert/mod.ts";
import {
  createFeedbackHandler,
  type FeedbackEvent,
  type FeedbackRow,
} from "./handler.ts";

const SECRET = "pulse-digest-test-secret";
const CANONICAL = "https://example.com/item|up|GitHub|Java/JVM|2026-10-19";
const SIGNATURE = "juS2D0bAY7J-mngDVHo_S5s4veZvndJzYNxJJqE4vPc";

function signedRequest(vote = "up", signature = SIGNATURE): Request {
  const params = new URLSearchParams({
    url: "https://example.com/item",
    vote,
    source: "GitHub",
    category: "Java/JVM",
    edition: "2026-10-19",
    sig: signature,
  });
  return new Request(`https://receiver.example/?${params}`);
}

function fixture(
  signingSecret = SECRET,
  insertError: { code: string; message: string } | null = null,
  throws = false,
) {
  const rows: FeedbackRow[] = [];
  const events: FeedbackEvent[] = [];
  const handler = createFeedbackHandler({
    signingSecret,
    insert: (row) => {
      rows.push(row);
      if (throws) {
        return Promise.reject(new Error("private-database-detail"));
      }
      return Promise.resolve({ error: insertError });
    },
    report: (event) => events.push(event),
  });
  return { rows, events, handler };
}

function assertOutcome(
  events: FeedbackEvent[],
  status: number,
  outcome: FeedbackEvent["outcome"],
) {
  assertEquals(events.length, 1);
  const [event] = events;
  assertEquals(event.event, "feedback_request");
  assertEquals(event.status, status);
  assertEquals(event.outcome, outcome);
  assert(/^[0-9a-f-]{36}$/.test(event.requestId));
  assert(Number.isFinite(event.durationMs) && event.durationMs >= 0);
  assertEquals(Object.keys(event).sort(), [
    "durationMs",
    "event",
    "outcome",
    "requestId",
    "status",
  ]);
  const payload = JSON.stringify(event);
  for (
    const privateValue of [
      SECRET,
      SIGNATURE,
      "https://example.com/item",
      "GitHub",
      "Java/JVM",
      "private-database-detail",
    ]
  ) {
    assert(!payload.includes(privateValue));
  }
}

Deno.test("accepts the Java HMAC vector and records one successful outcome", async () => {
  assertEquals(CANONICAL.split("|"), [
    "https://example.com/item",
    "up",
    "GitHub",
    "Java/JVM",
    "2026-10-19",
  ]);
  const { handler, rows, events } = fixture();
  const response = await handler(signedRequest());
  assertEquals(response.status, 200);
  assert((await response.text()).includes("więcej takich"));
  assertEquals(rows, [{
    item_url: "https://example.com/item",
    vote: "UP",
    source: "GitHub",
    category: "Java/JVM",
    edition: "2026-10-19",
  }]);
  assertOutcome(events, 200, "RECORDED");
});

Deno.test("rejects a flipped vote using the production verifier without recording it", async () => {
  const { handler, rows, events } = fixture();
  const response = await handler(signedRequest("down"));
  assertEquals(response.status, 400);
  assertEquals(rows.length, 0);
  assertOutcome(events, 400, "SIGNATURE_REJECTED");
});

Deno.test("invalid vote or missing item is rejected without a write", async (test) => {
  for (const query of ["vote=other&url=https%3A%2F%2Fexample.com", "vote=up"]) {
    await test.step(query, async () => {
      const { handler, rows, events } = fixture();
      const response = await handler(
        new Request(`https://receiver.example/?${query}`),
      );
      assertEquals(response.status, 400);
      assertEquals(rows.length, 0);
      assertOutcome(events, 400, "INVALID_LINK");
    });
  }
});

Deno.test("a missing signing secret refuses every vote without a write", async (test) => {
  const unsigned = new URLSearchParams({
    url: "https://example.com/item",
    vote: "up",
  });
  const requests = {
    signed: signedRequest(),
    unsigned: new Request(`https://receiver.example/?${unsigned}`),
  };
  for (const [name, request] of Object.entries(requests)) {
    await test.step(name, async () => {
      const { handler, rows, events } = fixture("");
      const response = await handler(request);
      assertEquals(response.status, 503);
      assertEquals(rows.length, 0);
      assertOutcome(events, 503, "SIGNING_NOT_CONFIGURED");
    });
  }
});

Deno.test("a blank signing secret counts as missing, as it does for the digest", async () => {
  const { handler, rows, events } = fixture("   ");
  const response = await handler(signedRequest());
  assertEquals(response.status, 503);
  assertEquals(rows.length, 0);
  assertOutcome(events, 503, "SIGNING_NOT_CONFIGURED");
});

Deno.test("an unsigned link is rejected without a write", async () => {
  const { handler, rows, events } = fixture();
  const response = await handler(signedRequest("up", ""));
  assertEquals(response.status, 400);
  assertEquals(rows.length, 0);
  assertOutcome(events, 400, "SIGNATURE_REJECTED");
});

Deno.test("a duplicate is reported separately while preserving the success page", async () => {
  const { handler, rows, events } = fixture(SECRET, {
    code: "23505",
    message: "private-database-detail",
  });
  const response = await handler(signedRequest());
  assertEquals(response.status, 200);
  assertEquals(rows.length, 1);
  assertOutcome(events, 200, "DUPLICATE");
});

Deno.test("an insert error or thrown failure produces a sanitized failure outcome", async (test) => {
  for (const throws of [false, true]) {
    await test.step(throws ? "thrown" : "returned", async () => {
      const { handler, rows, events } = fixture(SECRET, {
        code: "08006",
        message: "private-database-detail",
      }, throws);
      const response = await handler(signedRequest());
      assertEquals(response.status, 500);
      assert(!(await response.text()).includes("private-database-detail"));
      assertEquals(rows.length, 1);
      assertOutcome(events, 500, "INSERT_FAILED");
    });
  }
});

Deno.test("each request has its own correlation identifier", async () => {
  const { handler, events } = fixture();
  await handler(signedRequest());
  await handler(signedRequest());
  assertEquals(events.length, 2);
  assert(events[0].requestId !== events[1].requestId);
});
