const MAIL_TIMEOUT_MS = 10_000;

interface ResendConfiguration {
  readonly apiKey?: string;
  readonly from?: string;
  readonly to?: string;
}

/** A UTC-day idempotency key and stable payload prevent repeats from sending extra emails. */
export function createAlertSender(
  { apiKey, from, to }: ResendConfiguration,
  send: typeof fetch = fetch,
): (alert: { readonly idempotencyKey: string }) => Promise<void> {
  return async ({ idempotencyKey }) => {
    if (!apiKey || !from || !to) {
      throw new Error("Watchdog mail configuration unavailable");
    }
    const response = await send("https://api.resend.com/emails", {
      method: "POST",
      headers: {
        authorization: `Bearer ${apiKey}`,
        "content-type": "application/json",
        "idempotency-key": idempotencyKey,
      },
      body: JSON.stringify({
        from,
        to: [to],
        subject: "🚨 PulseDigest: niezależny watchdog wykrył problem",
        text: "Brak świeżego wydania lub nie udało się odczytać historii. " +
          "Sprawdź zdarzenie watchdog_check w logach Supabase Edge Functions.",
      }),
      signal: AbortSignal.timeout(MAIL_TIMEOUT_MS),
    });
    await response.body?.cancel();
    if (!response.ok) {
      throw new Error("Watchdog alert provider rejected the request");
    }
  };
}
