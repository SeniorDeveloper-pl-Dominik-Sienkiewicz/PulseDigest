import { timingSafeEqual } from "node:crypto";

const MAX_AGE_MS = 108 * 60 * 60 * 1000;
const TOKEN_PATTERN = /^[0-9a-f]{64}$/;

type AlertReason = "STALE" | "NO_REPORTS" | "READ_FAILED";
type WatchdogOutcome =
  | AlertReason
  | "UNAUTHORIZED"
  | "MISCONFIGURED"
  | "METHOD_REJECTED"
  | "HEALTHY"
  | "ALERT_FAILED";

export interface WatchdogEvent {
  readonly event: "watchdog_check";
  readonly status: number;
  readonly outcome: WatchdogOutcome;
  readonly requestId: string;
  readonly durationMs: number;
  readonly alertReason?: AlertReason;
}

interface WatchdogAlert {
  readonly reason: AlertReason;
  readonly idempotencyKey: string;
}

interface WatchdogDependencies {
  readonly token: string;
  readonly now: () => Date;
  readonly readLatest: () => Promise<string | null>;
  readonly sendAlert: (alert: WatchdogAlert) => Promise<void>;
  readonly report: (event: WatchdogEvent) => void;
}

export function createWatchdogHandler(
  { token, now, readLatest, sendAlert, report }: WatchdogDependencies,
): (request: Request) => Promise<Response> {
  return async (request: Request): Promise<Response> => {
    const requestId = crypto.randomUUID();
    const start = performance.now();
    const finish = (
      status: number,
      outcome: WatchdogOutcome,
      alertReason?: AlertReason,
    ): Response => {
      report({
        event: "watchdog_check",
        requestId,
        status,
        outcome,
        durationMs: performance.now() - start,
        alertReason,
      });
      return Response.json({ status: outcome, requestId }, {
        status,
        headers: { "cache-control": "no-store" },
      });
    };

    if (!TOKEN_PATTERN.test(token)) {
      return finish(503, "MISCONFIGURED");
    }
    if (!authorized(request.headers.get("authorization"), token)) {
      return finish(401, "UNAUTHORIZED");
    }
    if (request.method !== "POST") {
      return finish(405, "METHOD_REJECTED");
    }

    const checkedAt = now();
    const reason = await alertReason(readLatest, checkedAt);
    if (reason === null) {
      return finish(200, "HEALTHY");
    }
    try {
      await sendAlert({
        reason,
        idempotencyKey: `pulsedigest-watchdog/${
          checkedAt.toISOString().slice(0, 10)
        }`,
      });
    } catch {
      return finish(502, "ALERT_FAILED", reason);
    }
    return finish(503, reason);
  };
}

async function alertReason(
  readLatest: () => Promise<string | null>,
  now: Date,
): Promise<AlertReason | null> {
  let latest: string | null;
  try {
    latest = await readLatest();
  } catch {
    return "READ_FAILED";
  }
  if (latest === null) {
    return "NO_REPORTS";
  }
  const age = now.getTime() - Date.parse(latest);
  if (!Number.isFinite(age) || age < 0) {
    return "READ_FAILED";
  }
  return age > MAX_AGE_MS ? "STALE" : null;
}

function authorized(header: string | null, expected: string): boolean {
  const prefix = "Bearer ";
  if (header === null || !header.startsWith(prefix)) {
    return false;
  }
  const provided = header.slice(prefix.length);
  if (!TOKEN_PATTERN.test(provided)) {
    return false;
  }
  // Both tokens have the same fixed ASCII length before calling the native comparator.
  const encoder = new TextEncoder();
  return timingSafeEqual(encoder.encode(expected), encoder.encode(provided));
}
