type Vote = "UP" | "DOWN" | "SAVE";

export interface FeedbackRow {
  readonly item_url: string;
  readonly source: string | null;
  readonly category: string | null;
  readonly edition: string | null;
  readonly vote: Vote;
}

export interface FeedbackEvent {
  readonly event: "feedback_request";
  readonly requestId: string;
  readonly status: number;
  readonly outcome:
    | "RECORDED"
    | "DUPLICATE"
    | "INVALID_LINK"
    | "SIGNATURE_REJECTED"
    | "SIGNING_NOT_CONFIGURED"
    | "INSERT_FAILED";
  readonly durationMs: number;
}

interface HandlerDependencies {
  readonly signingSecret: string;
  readonly insert: (
    row: FeedbackRow,
  ) => Promise<{ error: { code: string } | null }>;
  readonly report: (event: FeedbackEvent) => void;
}

const VOTES = new Map<string, Vote>([
  ["up", "UP"],
  ["down", "DOWN"],
  ["save", "SAVE"],
]);

/** Unique-violation. The partial index on (item_url, edition) is doing its job, so this is success. */
const UNIQUE_VIOLATION = "23505";

export function createFeedbackHandler(
  { signingSecret, insert, report }: HandlerDependencies,
): (request: Request) => Promise<Response> {
  return async (request: Request): Promise<Response> => {
    const requestId = crypto.randomUUID();
    const start = performance.now();
    const finish = (
      status: number,
      outcome: FeedbackEvent["outcome"],
      message: string,
    ): Response => {
      report({
        event: "feedback_request",
        requestId,
        status,
        outcome,
        durationMs: performance.now() - start,
      });
      return page(status, message);
    };
    // The HMAC is the only authentication of this public endpoint, so it fails closed.
    if (!signingSecret.trim()) {
      return finish(
        503,
        "SIGNING_NOT_CONFIGURED",
        "Głosowanie jest chwilowo niedostępne. Spróbuj ponownie później.",
      );
    }

    const params = new URL(request.url).searchParams;
    const itemUrl = params.get("url") ?? "";
    const rawVote = params.get("vote") ?? "";
    const source = params.get("source") ?? "";
    const category = params.get("category") ?? "";
    const edition = params.get("edition") ?? "";
    const signature = params.get("sig") ?? "";

    // The batch emits lowercase; the column is CHECK (vote IN ('UP','DOWN','SAVE')) and both reading
    // queries match on the uppercase form. Normalising here is this function's defining obligation —
    // FeedbackVoteContractIT in the repository exists because nothing else states it.
    const vote = VOTES.get(rawVote.toLowerCase());
    if (!vote || !itemUrl) {
      return finish(400, "INVALID_LINK", "Nieprawidłowy link.");
    }

    const canonical = [
      itemUrl,
      rawVote.toLowerCase(),
      source,
      category,
      edition,
    ].join("|");
    if (!await signatureMatches(canonical, signature, signingSecret)) {
      // Deliberately indistinguishable from the 400 above: a verifier that explains which part
      // failed is a verifier that helps someone fix a forgery.
      return finish(400, "SIGNATURE_REJECTED", "Nieprawidłowy link.");
    }

    let error: { code: string } | null;
    try {
      ({ error } = await insert({
        item_url: itemUrl,
        source: source || null,
        category: category || null,
        edition: edition || null,
        vote,
      }));
    } catch {
      // Provider exceptions can contain the inserted data or connection details.
      return finish(
        500,
        "INSERT_FAILED",
        "Nie udało się zapisać głosu. Spróbuj ponownie później.",
      );
    }
    if (error && error.code !== UNIQUE_VIOLATION) {
      return finish(
        500,
        "INSERT_FAILED",
        "Nie udało się zapisać głosu. Spróbuj ponownie później.",
      );
    }
    // First vote wins. A duplicate is a successful reader response and a distinct operational event.
    return finish(200, error ? "DUPLICATE" : "RECORDED", confirmation(vote));
  };
}

/**
 * Constant-time comparison of the expected HMAC with the one in the link. `timingSafeEqual` on raw
 * bytes rather than `===` on strings: a short-circuiting comparison leaks, one byte at a time, how
 * much of a guessed signature was right.
 */
async function signatureMatches(
  canonical: string,
  provided: string,
  signingSecret: string,
): Promise<boolean> {
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(signingSecret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const mac = await crypto.subtle.sign(
    "HMAC",
    key,
    new TextEncoder().encode(canonical),
  );
  // URL-safe base64 without padding — the form HmacSigner produces on the Java side.
  const expected = btoa(String.fromCharCode(...new Uint8Array(mac)))
    .replaceAll("+", "-")
    .replaceAll("/", "_")
    .replaceAll("=", "");
  return timingSafeEqual(expected, provided);
}

function timingSafeEqual(a: string, b: string): boolean {
  const left = new TextEncoder().encode(a);
  const right = new TextEncoder().encode(b);
  // Lengths are public (the signature's length is fixed), so comparing them early leaks nothing.
  if (left.length !== right.length) {
    return false;
  }
  let difference = 0;
  for (let i = 0; i < left.length; i++) {
    difference |= left[i] ^ right[i];
  }
  return difference === 0;
}

function confirmation(vote: string): string {
  switch (vote) {
    case "UP":
      return "Zapisane: więcej takich. 👍";
    case "DOWN":
      return "Zapisane: mniej takich. 👎";
    default:
      return "Zapisane na później.";
  }
}

/** A page, not JSON: the caller is a person who clicked a link in an email. */
function page(status: number, message: string): Response {
  const body = `<!doctype html>
<html lang="pl"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>PulseDigest</title></head>
<body style="font:16px/1.5 -apple-system,BlinkMacSystemFont,'Segoe UI',sans-serif;
             max-width:32rem;margin:4rem auto;padding:0 1rem;color:#111">
<p>${message}</p>
<p style="color:#6b7280;font-size:14px">Możesz zamknąć tę kartę.</p>
</body></html>`;
  return new Response(body, {
    status,
    headers: {
      "content-type": "text/html; charset=utf-8",
      "cache-control": "no-store",
    },
  });
}
