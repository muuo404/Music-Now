# Crash ingest deployment

This is an independent Node 22+ Vercel Functions project. No app release or Android collection is enabled by deploying it. Reports have no automatic expiration and remain in Neon **until an operator manually deletes them**. Filtering cannot guarantee every frame is private; do not transmit real reports until the published privacy policy and Settings disclosure are ready.

## Security gates and setup

1. **Before using this database**, rotate/revoke the Neon owner credential disclosed earlier, privately in Neon. Do not paste the old or replacement credential in chat, source, `.env`, CI, logs, or issues. Use separate newly issued credentials for migrations and runtime.
2. Create an isolated disposable Neon branch/database for preview and acceptance testing. Never point Vercel Preview deployments to the production database. Disable/protect previews or give them dedicated preview credentials. Check branch and database names before applying any SQL.
3. In Neon SQL Editor on the intended branch, create a distinct login role, e.g. `musicnow_ingest`, using Neon's role UI or private console; give it a unique password, **not** the owner password. Keep the runtime connection string in Vercel settings only. With the rotated owner/migration role, run `npm ci` and `npm run migrate` from `server/`, setting `MIGRATION_DATABASE_URL` privately to the **direct, non-pooler** Neon connection URL for that branch. The CLI requires TLS, runs migration 001 in a transaction and can be rerun safely. Never set the migration URL on Vercel. Do not run migrations in a function or on startup.
4. As the owner in Neon SQL Editor, apply the following grants, replacing the example role name if needed:

```sql
GRANT USAGE ON SCHEMA public TO musicnow_ingest;
GRANT INSERT (report_id, schema_version, type, occurred_at, app_version,
              version_code, android_api, exception_class, stack)
  ON public.crash_reports TO musicnow_ingest;
GRANT SELECT (report_id) ON public.crash_reports TO musicnow_ingest;
```

The ingest role must not have owner, DDL, DELETE, or broad SELECT privileges. Confirm no broader privileges were inherited. `SELECT(report_id)` is needed for readiness, deduplication and the serialized row-count quota; the role cannot read report contents. The quota is 10,000 rows per branch and fails closed with 503; deleting rows manually restores capacity. Do not bypass the function with the runtime credential.

5. Import this repository into Vercel with **Root Directory `server`**, Framework Preset **Other**, a supported Node.js 22+ runtime, and `DATABASE_URL` set privately in Vercel project environment settings to **only** the least-privilege ingest role for the corresponding environment/branch. A compatible pooled runtime URL is acceptable; the migration URL must be direct. Deploy manually. Never expose the runtime or owner URL to the Android app. Protect or isolate Preview environments. Confirm HTTPS `GET /healthz` returns 200 and `GET /readyz` returns 200; readiness returns 503 if the schema, privileges or DB is unavailable. `/healthz` does not check the DB.
6. **Before exposing the public ingest endpoint**, configure and publish a Vercel Firewall/WAF per-IP rate-limit rule in the dashboard matching `POST /v1/crash-reports` (e.g. start at 10 requests/minute/IP, adjust for your users). Verify it actually returns 429 against a disposable branch without affecting other routes. WAF settings are not deployed by this repository; verify your Vercel plan supports the selected rule and that per-region counters/limits meet your threat model. A public endpoint cannot authenticate an embedded app key, and forged reports remain possible. Check Neon storage/compute usage and Vercel function invocation alerts and budgets regularly.

## Contract

`POST /v1/crash-reports` accepts `application/json` (optional UTF-8 charset). Required fields: `schema_version: 1`, UUID `report_id`, `type: java_crash | native_crash | anr`, UTC ISO `occurred_at`, `app_version`, positive integer `version_code`, and `android_api` (21-100). Optional `exception_class` and `stack` contain only class/frame identifiers, no exception messages or arbitrary text. Frames are newline-separated `package.Class.method(File.kt:line)` identifiers, up to 40 lines/8192 characters. No unknown fields, URLs, client identifiers, logcat, tokens, listening history, account data, exception messages, or free-form trace text. The app payload is limited to 16 KiB; the server bounds streamed bytes even when Content-Length is absent or incorrect (hard guard 20 KiB). A valid submission returns 202, including retries with the same UUID and no second row. Invalid input returns 400/413, WAF throttling 429, and missing DB/schema or full quota 503. Retry 429/503; 400/413 are terminal. There is no report read, list or delete HTTP endpoint. The raw payload, IP and User-Agent are never stored or logged by application code (Vercel infrastructure may retain request metadata under its own policies).

## Synthetic acceptance test

Run against a disposable Neon branch after rotation, migration, grants, deployment and WAF activation. The following POSIX-shell commands send only invented technical data; replace the base URL with your own public HTTPS base URL (no trailing slash):

```sh
BASE_URL=https://your-deployment.example
curl -i "$BASE_URL/healthz"
curl -i "$BASE_URL/readyz"
curl -i -H 'Content-Type: application/json' --data-binary '{"schema_version":1,"report_id":"7719f0ce-2337-43fa-9273-8cf7998eab01","type":"java_crash","occurred_at":"2026-12-14T12:00:00Z","app_version":"1.2.3","version_code":12,"android_api":35,"exception_class":"example.SyntheticCrash","stack":"example.SyntheticCrash.run(SyntheticCrash.kt:12)"}' "$BASE_URL/v1/crash-reports"
curl -i -H 'Content-Type: application/json' --data-binary '{"schema_version":1,"report_id":"7719f0ce-2337-43fa-9273-8cf7998eab01","type":"java_crash","occurred_at":"2026-12-14T12:00:00Z","app_version":"1.2.3","version_code":12,"android_api":35,"exception_class":"example.SyntheticCrash","stack":"example.SyntheticCrash.run(SyntheticCrash.kt:12)"}' "$BASE_URL/v1/crash-reports"
curl -i -H 'Content-Type: application/json' --data-binary '{"invalid":true}' "$BASE_URL/v1/crash-reports"
printf '%21000s' x | curl -i -H 'Content-Type: application/json' --data-binary @- "$BASE_URL/v1/crash-reports"
```

Expected: health 200, ready 200, two POSTs 202, invalid 400, oversize 413. In Neon SQL Editor for the **disposable branch**, verify exactly one row and then remove the fixture:

```sql
SELECT count(*) AS fixture_rows FROM public.crash_reports
WHERE report_id = '7719f0ce-2337-43fa-9273-8cf7998eab01';
DELETE FROM public.crash_reports
WHERE report_id = '7719f0ce-2337-43fa-9273-8cf7998eab01'
RETURNING report_id;
SELECT count(*) AS fixture_rows_after_delete FROM public.crash_reports
WHERE report_id = '7719f0ce-2337-43fa-9273-8cf7998eab01';
```

Expected counts 1 and 0, with exactly one returned deleted UUID. Reapply `npm run migrate` on this branch to verify idempotence. To test missing-schema readiness safely, use a fresh disposable branch **before** migration: `/readyz` must return 503 and POST must return 503; never drop production tables. Verify WAF throttling with safe synthetic requests to a disposable deployment, respecting its configured threshold.

## Operations and retention

Reports are only readable through the authenticated Neon SQL Editor. Inspect volume without exporting sensitive data: `SELECT type, count(*) FROM public.crash_reports GROUP BY type;` and `SELECT min(received_at), max(received_at), count(*) FROM public.crash_reports;`. Establish a calendar reminder to review volume and manually delete old reports; deletion is irreversible. In the correct branch, first check `SELECT count(*) FROM public.crash_reports WHERE received_at < now() - interval '30 days';`, then execute `DELETE FROM public.crash_reports WHERE received_at < now() - interval '30 days';` and verify the remaining count with the same SELECT. This is an example manual policy, **not** automatic expiry: without operator action, data is kept indefinitely. Neon backups/branch retention have separate settings and may retain copies; review them as part of privacy operations. Opting out in the future Android app will prevent future captures and delete unsent local reports but cannot retract already received rows.

## Local verification

`npm ci`, `npm test`, `npm run build` require no credentials and run in independent server CI. Database migration/insert and WAF behavior require a disposable Neon branch and deployed test endpoint; local unit tests cannot verify Neon privileges or Vercel routing/WAF.
