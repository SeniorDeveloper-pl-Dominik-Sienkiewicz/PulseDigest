# Independent PulseDigest watchdog

This Supabase Edge Function checks the freshness of the most recently generated report. An owner-managed Supabase Cron schedule runs independently of GitHub. Both watchdogs share the same database and email provider.

- [Owner setup](https://github.com/SeniorDeveloper-pl-Dominik-Sienkiewicz/PulseDigest/blob/52c8bcb9f6ccfce754c6e643f3f62475b731e4d5/watchdog/README.md#owner-setup-separate-from-ci)
- [Offline outage rehearsal](https://github.com/SeniorDeveloper-pl-Dominik-Sienkiewicz/PulseDigest/blob/52c8bcb9f6ccfce754c6e643f3f62475b731e4d5/watchdog/README.md#offline-outage-rehearsal)
- [Local verification and CI](https://github.com/SeniorDeveloper-pl-Dominik-Sienkiewicz/PulseDigest/blob/52c8bcb9f6ccfce754c6e643f3f62475b731e4d5/watchdog/README.md#local-verification-and-ci)
