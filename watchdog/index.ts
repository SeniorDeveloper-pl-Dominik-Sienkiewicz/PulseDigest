import { createClient } from "https://esm.sh/@supabase/supabase-js@2.118.0";
import { createWatchdogHandler } from "./handler.ts";
import { createAlertSender } from "./resend.ts";

const SUPABASE_TIMEOUT_MS = 10_000;

const supabase = createClient(
  Deno.env.get("SUPABASE_URL")!,
  Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
);
Deno.serve(createWatchdogHandler({
  token: Deno.env.get("WATCHDOG_TOKEN") ?? "",
  now: () => new Date(),
  readLatest: async () => {
    const { data, error } = await supabase.from("reports")
      .select("generated_at")
      .order("generated_at", { ascending: false })
      .limit(1)
      .abortSignal(AbortSignal.timeout(SUPABASE_TIMEOUT_MS))
      .maybeSingle();
    if (error || (data !== null && typeof data.generated_at !== "string")) {
      throw new Error("Latest edition timestamp unavailable");
    }
    return data?.generated_at ?? null;
  },
  sendAlert: createAlertSender({
    apiKey: Deno.env.get("RESEND_API_KEY"),
    from: Deno.env.get("DIGEST_FROM_EMAIL"),
    to: Deno.env.get("DIGEST_TO_EMAIL"),
  }),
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
