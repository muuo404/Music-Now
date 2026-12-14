import { parseReport } from './contract.js';
import type { ReportStore } from './db.js';

const MAX_BODY = 20 * 1024;
const MAX_APP_BODY = 16 * 1024;
const json = (status: number, body: object, extra: Record<string, string> = {}) =>
  Response.json(body, { status, headers: { 'cache-control': 'no-store', ...extra } });

export function createHandler(store: ReportStore | null) {
  return async (request: Request): Promise<Response> => {
    const path = new URL(request.url).pathname;
    if (path === '/healthz') {
      return request.method === 'GET' ? json(200, { status: 'ok' }) : json(405, { error: 'method_not_allowed' }, { allow: 'GET' });
    }
    if (path === '/readyz') {
      if (request.method !== 'GET') return json(405, { error: 'method_not_allowed' }, { allow: 'GET' });
      try {
        if (!store) throw new Error('not configured');
        await store.ready();
        return json(200, { status: 'ready' });
      } catch {
        return json(503, { error: 'unavailable' });
      }
    }
    if (path !== '/v1/crash-reports') return json(404, { error: 'not_found' });
    if (request.method !== 'POST') return json(405, { error: 'method_not_allowed' }, { allow: 'POST' });
    if (!/^application\/json(?:\s*;\s*charset=utf-8)?$/i.test(request.headers.get('content-type') ?? '')) return json(400, { error: 'invalid_content_type' });
    const length = request.headers.get('content-length');
    if (length !== null && /^\d+$/.test(length) && Number(length) > MAX_APP_BODY) return json(413, { error: 'too_large' });
    let bytes = 0;
    const chunks: Uint8Array[] = [];
    try {
      const reader = request.body?.getReader();
      if (!reader) return json(400, { error: 'invalid_body' });
      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        bytes += value.byteLength;
        if (bytes > MAX_BODY || bytes > MAX_APP_BODY) {
          await reader.cancel();
          return json(413, { error: 'too_large' });
        }
        chunks.push(value);
      }
    } catch {
      return json(400, { error: 'invalid_body' });
    }
    const body = new Uint8Array(bytes);
    let offset = 0;
    for (const chunk of chunks) { body.set(chunk, offset); offset += chunk.byteLength; }
    let parsed: unknown;
    try { parsed = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(body)); }
    catch { return json(400, { error: 'invalid_json' }); }
    const report = parseReport(parsed);
    if (!report) return json(400, { error: 'invalid_report' });
    try {
      if (!store) throw new Error('not configured');
      const result = await store.insert(report);
      if (result === 'full') return json(503, { error: 'unavailable' }, { 'retry-after': '3600' });
      return json(202, { status: 'accepted' });
    } catch {
      return json(503, { error: 'unavailable' }, { 'retry-after': '60' });
    }
  };
}
