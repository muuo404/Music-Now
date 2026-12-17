CREATE TABLE IF NOT EXISTS public.crash_reports (
  report_id uuid PRIMARY KEY,
  schema_version smallint NOT NULL CHECK (schema_version = 1),
  type text NOT NULL CHECK (type IN ('java_crash', 'native_crash', 'anr')),
  occurred_at timestamptz NOT NULL,
  received_at timestamptz NOT NULL DEFAULT now(),
  app_version varchar(64) NOT NULL CHECK (app_version ~ '^[A-Za-z0-9][A-Za-z0-9._+-]*$'),
  version_code integer NOT NULL CHECK (version_code > 0),
  android_api smallint NOT NULL CHECK (android_api BETWEEN 21 AND 100),
  exception_class varchar(200) CHECK (exception_class IS NULL OR exception_class ~ '^[A-Za-z_$][A-Za-z0-9_$]*(\.[A-Za-z_$][A-Za-z0-9_$]*)*$'),
  stack text CHECK (stack IS NULL OR length(stack) <= 8192)
);
CREATE INDEX IF NOT EXISTS crash_reports_received_at_idx ON public.crash_reports (received_at);
CREATE INDEX IF NOT EXISTS crash_reports_type_received_at_idx ON public.crash_reports (type, received_at);
