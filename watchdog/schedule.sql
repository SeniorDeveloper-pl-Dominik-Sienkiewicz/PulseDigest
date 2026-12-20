-- Owner-run setup after deploying pulsedigest-watchdog and creating the two Vault secrets.
-- Never run this as a Flyway application migration. No credentials are embedded here.
DO $setup$
DECLARE
    project_url text;
    watchdog_token text;
BEGIN
    IF (SELECT count(*) FROM vault.decrypted_secrets WHERE name = 'pulsedigest_watchdog_project_url') <> 1
       OR (SELECT count(*) FROM vault.decrypted_secrets WHERE name = 'pulsedigest_watchdog_token') <> 1 THEN
        RAISE EXCEPTION 'Configure the two watchdog Vault secrets before scheduling';
    END IF;
    SELECT decrypted_secret INTO project_url FROM vault.decrypted_secrets WHERE name = 'pulsedigest_watchdog_project_url';
    SELECT decrypted_secret INTO watchdog_token FROM vault.decrypted_secrets WHERE name = 'pulsedigest_watchdog_token';

    -- Pin the project's HTTPS API origin when creating the job. A later Vault URL change cannot
    -- redirect an existing scheduled request containing the token to another host.
    IF project_url IS NULL OR project_url !~ '^https://[a-z0-9]{20}\.supabase\.co/?$' THEN
        RAISE EXCEPTION 'Watchdog project URL must be a canonical HTTPS Supabase project origin';
    END IF;
    IF watchdog_token IS NULL OR watchdog_token !~ '^[0-9a-f]{64}$' THEN
        RAISE EXCEPTION 'Watchdog token must contain 64 lowercase hexadecimal characters';
    END IF;
    IF current_setting('cron.timezone', true) NOT IN ('GMT', 'UTC', 'Etc/UTC')
       OR current_setting('cron.timezone', true) IS NULL THEN
        RAISE EXCEPTION 'The watchdog schedule requires a UTC pg_cron timezone';
    END IF;

    PERFORM cron.schedule(
        'pulsedigest-independent-watchdog',
        '0 10 * * *',
        format($job$
            SELECT net.http_post(
                url := %L,
                headers := jsonb_build_object(
                    'Content-Type', 'application/json',
                    'Authorization', 'Bearer ' || (SELECT decrypted_secret FROM vault.decrypted_secrets
                                                  WHERE name = 'pulsedigest_watchdog_token')
                ),
                body := '{}'::jsonb,
                timeout_milliseconds := 30000
            ) AS request_id;
            $job$, rtrim(project_url, '/') || '/functions/v1/pulsedigest-watchdog')
    );
END;
$setup$;
