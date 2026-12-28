// Helpers that make the port behave like the Kotlin/JVM (and Python) originals.

/** Unicode-aware \b, as in Python and Android's ICU regex: JS's own \b only knows ASCII letters ("sì", "caffè"). */
const W = '[\\p{L}\\p{N}_]';
const B = `(?:(?<=${W})(?!${W})|(?<!${W})(?=${W}))`;

/** A RegExp from a Java/Python-style pattern: \b made Unicode-aware, always in Unicode mode. */
export function rx(src: string, flags = ''): RegExp {
  return new RegExp(src.split('\\b').join(B), flags.includes('u') ? flags : flags + 'u');
}

/** Code-unit order, like Kotlin's String.compareTo (never locale order). */
export function cmp(a: string | number, b: string | number): number {
  return a < b ? -1 : a > b ? 1 : 0;
}

/** Sort keys in order, like Kotlin's compareBy({..}, {..}). Stable (Array.prototype.sort is). */
export function by<T>(...keys: ((x: T) => string | number)[]) {
  return (a: T, b: T) => {
    for (const k of keys) {
      const c = cmp(k(a), k(b));
      if (c !== 0) return c;
    }
    return 0;
  };
}

/** Math.rint: halves to even. */
export function rint(x: number): number {
  const f = Math.floor(x);
  const d = x - f;
  if (d < 0.5) return f;
  if (d > 0.5) return f + 1;
  return f % 2 === 0 ? f : f + 1;
}

/** Python's round(x, 2) (half-even on the binary value), as Stats.round2. */
export function round2(x: number): number {
  return rint(x * 100) / 100;
}

export function median(xs: number[]): number | null {
  if (xs.length === 0) return null;
  const s = [...xs].sort((a, b) => a - b);
  const n = s.length;
  return n % 2 === 1 ? s[n >> 1] : (s[n / 2 - 1] + s[n / 2]) / 2;
}

export function words(t: string): number {
  return t.trim().split(/\s+/).filter((w) => w.length > 0).length;
}

export function isBlank(t: string | null | undefined): boolean {
  return t == null || t.trim().length === 0;
}

export function countBy<T>(xs: Iterable<T>, key: (x: T) => string = (x) => String(x)): Map<string, number> {
  const m = new Map<string, number>();
  for (const x of xs) {
    const k = key(x);
    m.set(k, (m.get(k) ?? 0) + 1);
  }
  return m;
}

/** First entry with the highest count (Kotlin maxByOrNull keeps the first). */
export function maxEntry<K>(m: Map<K, number>): K | null {
  let best: K | null = null;
  let bv = -Infinity;
  for (const [k, v] of m) if (v > bv) { best = k; bv = v; }
  return best;
}

export function capitalize(s: string): string {
  return s.length ? s[0].toUpperCase() + s.slice(1) : s;
}

export function isLowerCaseChar(c: string | undefined): boolean {
  return !!c && c !== c.toUpperCase() && c === c.toLowerCase();
}

export function isLetter(c: string): boolean {
  return /\p{L}/u.test(c);
}

// ---------------- time zones ----------------

const fmts = new Map<string, Intl.DateTimeFormat>();
const offsets = new Map<string, number>();

function formatter(zone: string) {
  let f = fmts.get(zone);
  if (!f) {
    f = new Intl.DateTimeFormat('en-US', {
      timeZone: zone, hourCycle: 'h23', year: 'numeric', month: 'numeric', day: 'numeric',
      hour: 'numeric', minute: 'numeric', second: 'numeric',
    });
    fmts.set(zone, f);
  }
  return f;
}

/** Offset of [zone] from UTC at instant [ts], in ms. Offsets change on whole hours: cached per hour. */
export function offsetAt(ts: number, zone: string): number {
  const h = Math.floor(ts / 3_600_000);
  const key = zone + '|' + h;
  let o = offsets.get(key);
  if (o === undefined) {
    const t0 = h * 3_600_000;
    const p: Record<string, number> = {};
    for (const part of formatter(zone).formatToParts(new Date(t0))) if (part.type !== 'literal') p[part.type] = Number(part.value);
    o = Date.UTC(p.year, p.month - 1, p.day, p.hour, p.minute, p.second) - t0;
    offsets.set(key, o);
  }
  return o;
}

export interface Zoned { year: number; month: number; day: number; hour: number; minute: number; dow: number /* 1 = Monday */ }

export function zoned(ts: number, zone: string): Zoned {
  const d = new Date(ts + offsetAt(ts, zone));
  return {
    year: d.getUTCFullYear(), month: d.getUTCMonth() + 1, day: d.getUTCDate(),
    hour: d.getUTCHours(), minute: d.getUTCMinutes(), dow: ((d.getUTCDay() + 6) % 7) + 1,
  };
}

/** LocalDateTime.atZone(zone).toInstant(): in a gap the offset before it, in an overlap the earlier instant. */
export function localToEpoch(y: number, mo: number, d: number, h: number, mi: number, zone: string): number {
  const utc = Date.UTC(y, mo - 1, d, h, mi);
  const before = offsetAt(utc - 86_400_000, zone);
  const after = offsetAt(utc + 86_400_000, zone);
  const valid = [utc - before, utc - after].filter((t) => offsetAt(t, zone) === utc - t);
  if (valid.length) return Math.min(...valid);
  return utc - before;
}

export const MESI = 'gen feb mar apr mag giu lug ago set ott nov dic'.split(' ');
export const MESI_LUNGHI = 'gennaio febbraio marzo aprile maggio giugno luglio agosto settembre ottobre novembre dicembre'.split(' ');

/** Month abbreviations of Italian and English exports -> 1..12. */
export const MONTHS: Record<string, number> = Object.fromEntries([
  ...MESI.map((m, i) => [m, i + 1]),
  ...'jan feb mar apr may jun jul aug sep oct nov dec'.split(' ').map((m, i) => [m, i + 1]),
]);

export function localZone(): string {
  return Intl.DateTimeFormat().resolvedOptions().timeZone || 'Europe/Rome';
}
