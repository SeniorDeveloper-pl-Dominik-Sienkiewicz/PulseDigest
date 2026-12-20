import {
  assert,
  assertEquals,
  assertRejects,
} from "https://deno.land/std@0.224.0/assert/mod.ts";
import { createWatchdogHandler, type WatchdogEvent } from "./handler.ts";
import { createAlertSender } from "./resend.ts";

const now = new Date("2026-12-20T10:00:00Z");
const token = "ab".repeat(32);
const privateDetail = "private-database-detail";

function fixture(
  latest: string | null,
  readFails = false,
  mailFails = false,
  configuredToken = token,
) {
  const events: WatchdogEvent[] = [];
  const alerts: { reason: string; idempotencyKey: string }[] = [];
  let reads = 0;
  const handler = createWatchdogHandler({
    token: configuredToken,
    now: () => now,
    readLatest: () => {
      reads++;
      return readFails
        ? Promise.reject(new Error(privateDetail))
        : Promise.resolve(latest);
    },
    sendAlert: (alert) => {
      alerts.push(alert);
      return mailFails
        ? Promise.reject(new Error(privateDetail))
        : Promise.resolve();
    },
    report: (event) => events.push(event),
  });
  return { handler, events, alerts, reads: () => reads };
}

function request(authorization = `Bearer ${token}`, method = "POST"): Request {
  return new Request("https://watchdog.example", {
    method,
    headers: { authorization },
  });
}

function assertEvent(
  events: WatchdogEvent[],
  status: number,
  outcome: WatchdogEvent["outcome"],
) {
  assertEquals(events.length, 1);
  const [event] = events;
  assertEquals(event.event, "watchdog_check");
  assertEquals(event.status, status);
  assertEquals(event.outcome, outcome);
  assert(/^[0-9a-f-]{36}$/.test(event.requestId));
  assert(Number.isFinite(event.durationMs) && event.durationMs >= 0);
  assert(!JSON.stringify(event).includes(token));
  assert(!JSON.stringify(event).includes(privateDetail));
}

Deno.test("an absent, malformed or wrong token cannot read or send anything", async (test) => {
  for (const supplied of ["", "Bearer short", `Bearer ${"cd".repeat(32)}`]) {
    await test.step(supplied.length.toString(), async () => {
      const { handler, events, alerts, reads } = fixture(null);
      const response = await handler(request(supplied));
      assertEquals(response.status, 401);
      assertEquals(reads(), 0);
      assertEquals(alerts.length, 0);
      assertEvent(events, 401, "UNAUTHORIZED");
    });
  }
});

Deno.test("missing configuration fails closed and non-POST is rejected", async () => {
  const missing = fixture(null, false, false, "");
  assertEquals((await missing.handler(request())).status, 503);
  assertEquals(missing.reads(), 0);
  assertEquals(missing.alerts.length, 0);
  assertEvent(missing.events, 503, "MISCONFIGURED");
  const method = fixture(null);
  assertEquals((await method.handler(request(undefined, "GET"))).status, 405);
  assertEquals(method.reads(), 0);
  assertEvent(method.events, 405, "METHOD_REJECTED");
});

Deno.test("the 108h boundary is healthy and older by 1ms is stale", async () => {
  const boundary = new Date(now.getTime() - 108 * 60 * 60 * 1000);
  const healthy = fixture(boundary.toISOString());
  assertEquals((await healthy.handler(request())).status, 200);
  assertEquals(healthy.alerts.length, 0);
  assertEvent(healthy.events, 200, "HEALTHY");
  const stale = fixture(new Date(boundary.getTime() - 1).toISOString());
  assertEquals((await stale.handler(request())).status, 503);
  assertEquals(stale.alerts, [{
    reason: "STALE",
    idempotencyKey: "pulsedigest-watchdog/2026-12-20",
  }]);
  assertEvent(stale.events, 503, "STALE");
});

Deno.test("empty report history and an unreadable or invalid timestamp signal distinct failures", async (test) => {
  const cases = [
    { latest: null, readFails: false, outcome: "NO_REPORTS" },
    { latest: null, readFails: true, outcome: "READ_FAILED" },
    { latest: "not-a-date", readFails: false, outcome: "READ_FAILED" },
    {
      latest: "2026-12-21T10:00:00Z",
      readFails: false,
      outcome: "READ_FAILED",
    },
  ] as const;
  for (const entry of cases) {
    await test.step(`${entry.outcome}-${entry.latest}-${entry.readFails}`, async () => {
      const { handler, events, alerts } = fixture(
        entry.latest,
        entry.readFails,
      );
      const response = await handler(request());
      assertEquals(response.status, 503);
      assert(!(await response.text()).includes(privateDetail));
      assertEquals(alerts, [{
        reason: entry.outcome,
        idempotencyKey: "pulsedigest-watchdog/2026-12-20",
      }]);
      assertEvent(events, 503, entry.outcome);
    });
  }
});

Deno.test("an alert delivery failure is visible without leaking provider details", async () => {
  const { handler, events, alerts } = fixture(null, false, true);
  const response = await handler(request());
  assertEquals(response.status, 502);
  assert(!(await response.text()).includes(privateDetail));
  assertEquals(alerts.length, 1);
  assertEvent(events, 502, "ALERT_FAILED");
});

Deno.test("authorized retries use the same provider idempotency key", async () => {
  const { handler, alerts, events } = fixture(null);
  await handler(request());
  await handler(request());
  assertEquals(alerts.length, 2);
  assertEquals(alerts[0].idempotencyKey, alerts[1].idempotencyKey);
  assert(events[0].requestId !== events[1].requestId);
});

Deno.test("Resend retries have the same provider key and payload and each request has a timeout signal", async () => {
  const requests: {
    endpoint: string;
    headers: Headers;
    body: BodyInit | null | undefined;
    signal: AbortSignal | null | undefined;
  }[] = [];
  const sender = createAlertSender({
    apiKey: "synthetic-key",
    from: "from@example.invalid",
    to: "to@example.invalid",
  }, (endpoint, init) => {
    requests.push({
      endpoint: String(endpoint),
      headers: new Headers(init?.headers),
      body: init?.body,
      signal: init?.signal,
    });
    return Promise.resolve(new Response(null, { status: 200 }));
  });
  const alert = { idempotencyKey: "pulsedigest-watchdog/2026-12-20" };
  await sender(alert);
  await sender(alert);
  assertEquals(requests.length, 2);
  for (const entry of requests) {
    assertEquals(entry.endpoint, "https://api.resend.com/emails");
    assertEquals(entry.headers.get("idempotency-key"), alert.idempotencyKey);
    assertEquals(entry.headers.get("authorization"), "Bearer synthetic-key");
    assert(entry.signal instanceof AbortSignal);
  }
  assertEquals(requests[0].body, requests[1].body);
});

Deno.test("Resend rejects provider failures without exposing the response body and skips unconfigured sends", async () => {
  let requests = 0;
  const transport: typeof fetch = () => {
    requests++;
    return Promise.resolve(new Response(privateDetail, { status: 429 }));
  };
  const alert = { idempotencyKey: "pulsedigest-watchdog/2026-12-20" };
  const unconfigured = createAlertSender({}, transport);
  await assertRejects(
    () => unconfigured(alert),
    Error,
    "Watchdog mail configuration unavailable",
  );
  assertEquals(requests, 0);
  const configured = createAlertSender({
    apiKey: "synthetic-key",
    from: "from@example.invalid",
    to: "to@example.invalid",
  }, transport);
  const error = await assertRejects(
    () => configured(alert),
    Error,
    "Watchdog alert provider rejected the request",
  );
  assert(!error.message.includes(privateDetail));
  assertEquals(requests, 1);
});

Deno.test("read and mail outage recovery is independent across UTC days", async () => {
  const events: WatchdogEvent[] = [];
  const keys: string[] = [];
  let checkedAt = now;
  let databaseUp = false;
  const handler = createWatchdogHandler({
    token,
    now: () => checkedAt,
    readLatest: () =>
      databaseUp
        ? Promise.resolve(checkedAt.toISOString())
        : Promise.reject(new Error(privateDetail)),
    sendAlert: ({ idempotencyKey }) => {
      keys.push(idempotencyKey);
      return keys.length === 1
        ? Promise.reject(new Error(privateDetail))
        : Promise.resolve();
    },
    report: (event) => events.push(event),
  });

  assertEquals((await handler(request())).status, 502);
  assertEvent(events, 502, "ALERT_FAILED");
  assertEquals(events[0].alertReason, "READ_FAILED");
  assertEquals((await handler(request())).status, 503);
  checkedAt = new Date("2026-12-21T00:00:00Z");
  assertEquals((await handler(request())).status, 503);
  databaseUp = true;
  assertEquals((await handler(request())).status, 200);
  assertEquals(keys, [
    "pulsedigest-watchdog/2026-12-20",
    "pulsedigest-watchdog/2026-12-20",
    "pulsedigest-watchdog/2026-12-21",
  ]);
  assertEquals(events.map((event) => event.outcome), [
    "ALERT_FAILED",
    "READ_FAILED",
    "READ_FAILED",
    "HEALTHY",
  ]);
  assertEquals(new Set(events.map((event) => event.requestId)).size, 4);
  assert(!JSON.stringify(events).includes(privateDetail));
});

Deno.test("concurrent outage probes share the daily key and retain distinct traces", async () => {
  const { handler, alerts, events, reads } = fixture(null, true);
  const responses = await Promise.all([handler(request()), handler(request())]);
  assertEquals(responses.map((response) => response.status), [503, 503]);
  assertEquals(reads(), 2);
  assertEquals(alerts.length, 2);
  assertEquals(alerts[0], alerts[1]);
  assertEquals(alerts[0].reason, "READ_FAILED");
  assertEquals(events.length, 2);
  assert(events[0].requestId !== events[1].requestId);
});
