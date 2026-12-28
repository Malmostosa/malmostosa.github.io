// The merged history lives in IndexedDB, on this device only. Maps and Sets are stored as they are (structured clone).
import type { ExportData } from './core/model';

const DB = 'malmostosa';
const STORE = 'kv';

function open(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const r = indexedDB.open(DB, 1);
    r.onupgradeneeded = () => r.result.createObjectStore(STORE);
    r.onsuccess = () => resolve(r.result);
    r.onerror = () => reject(r.error);
  });
}

async function tx<T>(mode: IDBTransactionMode, f: (s: IDBObjectStore) => IDBRequest<T>): Promise<T> {
  const db = await open();
  try {
    return await new Promise<T>((resolve, reject) => {
      const t = db.transaction(STORE, mode);
      const req = f(t.objectStore(STORE));
      t.oncomplete = () => resolve(req.result);
      t.onerror = () => reject(t.error);
      t.onabort = () => reject(t.error);
    });
  } finally {
    db.close();
  }
}

export async function load(): Promise<ExportData | null> {
  return ((await tx('readonly', (s) => s.get('data'))) as ExportData | undefined) ?? null;
}

export async function save(d: ExportData): Promise<void> {
  await tx('readwrite', (s) => s.put(d, 'data'));
  // ask the browser not to evict it (Safari keeps a Home-screen app's data anyway)
  navigator.storage?.persist?.().catch(() => {});
}

export async function wipe(): Promise<void> {
  await tx('readwrite', (s) => s.clear());
}
