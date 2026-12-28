import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { Builder, wanted, type RawExport } from '../src/core/export';
import { readZip } from '../src/core/zip';

const RES = fileURLToPath(new URL('../../android/app/src/test/resources/', import.meta.url));

export function resource(name: string): Buffer {
  return readFileSync(RES + name);
}

export function json(name: string): any {
  return JSON.parse(resource(name).toString('utf-8'));
}

export async function builder(name: string): Promise<Builder> {
  const b = new Builder();
  await readZip(new Blob([new Uint8Array(resource(name))]), wanted, (p, t) => b.add(p, t));
  return b;
}

export async function raw(name: string): Promise<RawExport> {
  return (await builder(name)).raw();
}
