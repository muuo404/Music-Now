import { neon } from '@neondatabase/serverless';
import type { CrashReport } from './contract.js';

export interface ReportStore {
  ready(): Promise<void>;
  insert(report: CrashReport): Promise<'accepted' | 'full'>;
}

const MAX_ROWS = 10000;

export function createStore(url: string): ReportStore {
  const sql = neon(url);
  return {
    async ready() {
      await sql`SELECT report_id FROM public.crash_reports LIMIT 0`;
    },
    async insert(report) {
      // One HTTP transaction holds this lock across the count and insert, across all function instances.
      const [, rows] = await sql.transaction([
        sql`SELECT pg_advisory_xact_lock(39175, 1)`,
        sql`WITH existing AS (
          SELECT report_id FROM public.crash_reports WHERE report_id = ${report.report_id}::uuid
        ), inserted AS (
          INSERT INTO public.crash_reports
            (report_id, schema_version, type, occurred_at, app_version, version_code, android_api, exception_class, stack)
          SELECT ${report.report_id}::uuid, ${report.schema_version}, ${report.type}, ${report.occurred_at}::timestamptz,
                 ${report.app_version}, ${report.version_code}, ${report.android_api}, ${report.exception_class}, ${report.stack}
          WHERE (SELECT count(*) FROM public.crash_reports) < ${MAX_ROWS}
          ON CONFLICT (report_id) DO NOTHING
          RETURNING report_id
        )
        SELECT EXISTS (SELECT 1 FROM existing) OR EXISTS (SELECT 1 FROM inserted) AS accepted`
      ]);
      return rows[0]?.accepted === true ? 'accepted' : 'full';
    }
  };
}
