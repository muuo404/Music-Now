import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { Client } from 'pg';

const connectionString = process.env.MIGRATION_DATABASE_URL ?? process.env.DATABASE_URL;
if (!connectionString) throw new Error('Set DATABASE_URL (or MIGRATION_DATABASE_URL) privately for a direct Neon connection');
const url = new URL(connectionString);
if (url.protocol !== 'postgresql:' && url.protocol !== 'postgres:') throw new Error('Expected PostgreSQL URL');
if (url.hostname.includes('-pooler.')) console.warn('Warning: pooler connection; direct host preferred for DDL');
if (url.searchParams.has('sslmode')) url.searchParams.delete('sslmode');

const client = new Client({ connectionString: url.toString(), ssl: { rejectUnauthorized: true } });
try {
  await client.connect();
  await client.query('BEGIN');
  await client.query('CREATE TABLE IF NOT EXISTS public.schema_migrations (version integer PRIMARY KEY, applied_at timestamptz NOT NULL DEFAULT now())');
  const { rows } = await client.query('SELECT version FROM public.schema_migrations WHERE version = $1', [1]);
  if (rows.length === 0) {
    const migration = await readFile(fileURLToPath(new URL('../migrations/001_crash_reports.sql', import.meta.url)), 'utf8');
    await client.query(migration);
    await client.query('INSERT INTO public.schema_migrations (version) VALUES ($1)', [1]);
  }
  await client.query('COMMIT');
  console.info('Migration 001 applied or already present');
} catch {
  await client.query('ROLLBACK').catch(() => {});
  throw new Error('Migration failed; verify direct connection, schema permissions, and branch (credentials omitted)');
} finally {
  await client.end();
}
