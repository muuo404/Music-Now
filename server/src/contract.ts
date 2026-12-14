export type CrashReport = {
  schema_version: 1;
  report_id: string;
  type: 'java_crash' | 'native_crash' | 'anr';
  occurred_at: string;
  app_version: string;
  version_code: number;
  android_api: number;
  exception_class: string | null;
  stack: string | null;
};

const required = ['schema_version', 'report_id', 'type', 'occurred_at', 'app_version', 'version_code', 'android_api'];
const allowed = new Set([...required, 'exception_class', 'stack']);
const identifier = /^[A-Za-z_$][A-Za-z0-9_$]*(?:[.$][A-Za-z_$][A-Za-z0-9_$]*)*$/;
const frame = /^[A-Za-z_$][A-Za-z0-9_$.]*(?:\.[A-Za-z_$][A-Za-z0-9_$]*)\([A-Za-z0-9_$.\-]{1,120}(?::[0-9]{1,6})?\)$/;

export function parseReport(value: unknown): CrashReport | null {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return null;
  const v = value as Record<string, unknown>;
  if (Object.keys(v).some((key) => !allowed.has(key)) || required.some((key) => !Object.hasOwn(v, key))) return null;
  if (v.schema_version !== 1 || typeof v.report_id !== 'string' ||
      !/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(v.report_id)) return null;
  if (v.type !== 'java_crash' && v.type !== 'native_crash' && v.type !== 'anr') return null;
  if (typeof v.occurred_at !== 'string' || !/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,3})?Z$/.test(v.occurred_at) ||
      !Number.isFinite(Date.parse(v.occurred_at))) return null;
  if (typeof v.app_version !== 'string' || !/^[A-Za-z0-9][A-Za-z0-9._+-]{0,63}$/.test(v.app_version)) return null;
  if (!Number.isSafeInteger(v.version_code) || (v.version_code as number) < 1 || (v.version_code as number) > 2147483647 ||
      !Number.isSafeInteger(v.android_api) || (v.android_api as number) < 21 || (v.android_api as number) > 100) return null;
  if (v.exception_class != null && (typeof v.exception_class !== 'string' || v.exception_class.length > 200 || !identifier.test(v.exception_class))) return null;
  if (v.stack != null && (typeof v.stack !== 'string' || v.stack.length > 8192 ||
      v.stack.split('\n').length > 40 || v.stack.split('\n').some((line) => line.length > 180 || !frame.test(line)))) return null;
  // No free-form text, messages, URLs, or arbitrary extra fields are persisted.
  return {
    schema_version: 1, report_id: v.report_id.toLowerCase(),
    type: v.type as CrashReport['type'], occurred_at: v.occurred_at,
    app_version: v.app_version, version_code: v.version_code as number,
    android_api: v.android_api as number,
    exception_class: (v.exception_class as string | null | undefined) ?? null,
    stack: (v.stack as string | null | undefined) ?? null
  };
}
