import assert from 'node:assert/strict';
import { test } from 'node:test';
import { createHandler } from '../src/handler.js';
import { parseReport } from '../src/contract.js';
import type { CrashReport } from '../src/contract.js';
import type { ReportStore } from '../src/db.js';

const fixture = {
  schema_version: 1,
  report_id: '7719f0ce-2337-43fa-9273-8cf7998eab01',
  type: 'java_crash',
  occurred_at: '2026-12-14T12:00:00Z',
  app_version: '1.2.3',
  version_code: 12,
  android_api: 35,
  exception_class: 'java.lang.IllegalStateException',
  stack: 'com.cloudmint.musicnow.MainActivity.onCreate(MainActivity.kt:12)'
};

function request(path: string, value: unknown = fixture, headers: Record<string, string> = {}) {
  return new Request(`https://example.test${path}`, {
    method: 'POST', headers: { 'content-type': 'application/json', ...headers }, body: JSON.stringify(value)
  });
}

test('validates exact fields and strips missing optional fields to null', () => {
  assert.equal(parseReport({ ...fixture, email: 'private@example.test' }), null);
  assert.equal(parseReport({ ...fixture, exception_class: 'java.lang.Error: secret' }), null);
  assert.equal(parseReport({ ...fixture, stack: 'https://example.test/private?token=secret' }), null);
  assert.equal(parseReport({ ...fixture, occurred_at: 'nonsense' }), null);
  assert.equal(parseReport({ ...fixture, android_api: 0 }), null);
  assert.equal(parseReport({ ...fixture, stack: 'a.b(foo.java:1)\n'.repeat(41) }), null);
  const { stack, exception_class, ...minimal } = fixture;
  assert.deepEqual({ ...parseReport(minimal) }, { ...minimal, stack: null, exception_class: null });
});

test('accepts retries without a second row; omits private content from responses', async () => {
  const saved = new Map<string, CrashReport>();
  const store: ReportStore = {
    ready: async () => {},
    insert: async (report) => { saved.set(report.report_id, saved.get(report.report_id) ?? report); return 'accepted'; }
  };
  const handle = createHandler(store);
  assert.equal((await handle(request('/v1/crash-reports'))).status, 202);
  const retry = await handle(request('/v1/crash-reports'));
  assert.equal(retry.status, 202);
  assert.equal(saved.size, 1);
  assert.doesNotMatch(await retry.text(), /IllegalStateException|cloudmint/);
});

test('enforces byte cap regardless of Content-Length', async () => {
  const handle = createHandler(null);
  for (const headers of [{} as Record<string, string>, { 'content-length': '1' }, { 'content-length': '9999999' }]) {
    const result = await handle(request('/v1/crash-reports', { ...fixture, stack: 'x'.repeat(21 * 1024) }, headers));
    assert.equal(result.status, 413);
  }
  assert.equal((await handle(request('/v1/crash-reports', fixture, { 'content-type': 'text/plain' }))).status, 400);
  assert.equal((await handle(new Request('https://example.test/v1/crash-reports', { method: 'POST', headers: { 'content-type': 'application/json' }, body: '{' }))).status, 400);
});

test('health, readiness, routes, and methods are restricted', async () => {
  const handle = createHandler({ ready: async () => {}, insert: async () => 'accepted' });
  assert.equal((await handle(new Request('https://example.test/healthz'))).status, 200);
  assert.equal((await handle(new Request('https://example.test/readyz'))).status, 200);
  assert.equal((await handle(new Request('https://example.test/v1/crash-reports'))).status, 405);
  assert.equal((await handle(new Request('https://example.test/v1/crash-reports', { method: 'DELETE' }))).status, 405);
  assert.equal((await handle(new Request('https://example.test/v1/crash-reports/abc'))).status, 404);
  assert.equal((await handle(new Request('https://example.test/readyz', { method: 'POST' }))).status, 405);
});

test('quota, missing config, and database errors fail closed without logging', async () => {
  const handle = createHandler({ ready: async () => { throw new Error('secret'); }, insert: async () => 'full' });
  assert.equal((await handle(new Request('https://example.test/readyz'))).status, 503);
  assert.equal((await handle(request('/v1/crash-reports'))).status, 503);
  assert.equal((await createHandler(null)(request('/v1/crash-reports'))).status, 503);
  const failed = createHandler({ ready: async () => {}, insert: async () => { throw new Error('private DB string'); } });
  const result = await failed(request('/v1/crash-reports'));
  assert.equal(result.status, 503);
  assert.doesNotMatch(await result.text(), /private|secret/);
});
