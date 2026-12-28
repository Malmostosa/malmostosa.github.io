import { inflateSync } from 'fflate';

/**
 * Reads the files we want out of a zip without loading the whole zip: the central directory says where each file
 * is, so a multi-gigabyte export (mostly photos and videos) costs only the JSON/HTML we read. Zip64 supported.
 * Files come in the order they sit in the zip, like Java's ZipInputStream.
 */
export async function readZip(
  blob: Blob,
  wanted: (path: string) => boolean,
  sink: (path: string, text: string) => void,
): Promise<number> {
  const size = blob.size;
  const tailLen = Math.min(size, 65_557);
  const tail = await bytes(blob, size - tailLen, size);
  let eocd = -1;
  for (let i = tail.length - 22; i >= 0; i--) {
    if (u32(tail, i) === 0x06054b50) { eocd = i; break; }
  }
  if (eocd < 0) throw new Error('Questo file non sembra uno zip.');
  let count = u16(tail, eocd + 10);
  let cdSize = u32(tail, eocd + 12);
  let cdOffset = u32(tail, eocd + 16);
  if (count === 0xffff || cdSize === 0xffffffff || cdOffset === 0xffffffff) {
    const loc = eocd - 20;
    if (loc >= 0 && u32(tail, loc) === 0x07064b50) {
      const z64at = u64(tail, loc + 8);
      const z = await bytes(blob, z64at, z64at + 56);
      if (u32(z, 0) !== 0x06064b50) throw new Error('Zip64 non valido.');
      count = u64(z, 32);
      cdSize = u64(z, 40);
      cdOffset = u64(z, 48);
    }
  }
  const cd = await bytes(blob, cdOffset, cdOffset + cdSize);
  const names = new TextDecoder('utf-8');
  const entries: { name: string; method: number; comp: number; local: number }[] = [];
  let p = 0;
  for (let n = 0; n < count && p + 46 <= cd.length; n++) {
    if (u32(cd, p) !== 0x02014b50) break;
    const method = u16(cd, p + 10);
    let comp = u32(cd, p + 20);
    let uncomp = u32(cd, p + 24);
    const nameLen = u16(cd, p + 28), extraLen = u16(cd, p + 30), commentLen = u16(cd, p + 32);
    let local = u32(cd, p + 42);
    const name = names.decode(cd.subarray(p + 46, p + 46 + nameLen));
    // zip64 extra field: the 64-bit values, only for the fields set to 0xFFFFFFFF
    let e = p + 46 + nameLen;
    const end = e + extraLen;
    while (e + 4 <= end) {
      const id = u16(cd, e), len = u16(cd, e + 2);
      if (id === 0x0001) {
        let q = e + 4;
        if (uncomp === 0xffffffff) { uncomp = u64(cd, q); q += 8; }
        if (comp === 0xffffffff) { comp = u64(cd, q); q += 8; }
        if (local === 0xffffffff) { local = u64(cd, q); q += 8; }
      }
      e += 4 + len;
    }
    p = end + commentLen;
    if (!name.endsWith('/') && wanted(name)) entries.push({ name, method, comp, local });
  }
  entries.sort((a, b) => a.local - b.local);
  const utf8 = new TextDecoder('utf-8');
  for (const en of entries) {
    const h = await bytes(blob, en.local, en.local + 30);
    if (u32(h, 0) !== 0x04034b50) continue;
    const start = en.local + 30 + u16(h, 26) + u16(h, 28);
    const raw = await bytes(blob, start, start + en.comp);
    let data: Uint8Array;
    if (en.method === 0) data = raw;
    else if (en.method === 8) data = inflateSync(raw);
    else continue;
    sink(en.name, utf8.decode(data));
  }
  return entries.length;
}

async function bytes(b: Blob, from: number, to: number): Promise<Uint8Array> {
  return new Uint8Array(await b.slice(from, to).arrayBuffer());
}
function u16(a: Uint8Array, i: number) { return a[i] | (a[i + 1] << 8); }
function u32(a: Uint8Array, i: number) { return (a[i] | (a[i + 1] << 8) | (a[i + 2] << 16)) + a[i + 3] * 0x1000000; }
function u64(a: Uint8Array, i: number) { return u32(a, i) + u32(a, i + 4) * 0x100000000; }
